"""离线回归：游客凭证、发送确认丢失重投与消息落库去重；不访问模型或中间件。"""
import sys
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import AsyncMock, MagicMock, patch

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from fastapi import HTTPException
from sqlalchemy import create_engine, select
from sqlalchemy.orm import Session
from sqlalchemy.exc import IntegrityError

from app.common import guest_session
from app.database import mq
from app.database.models import AgentMessage
from app.services import message_service
from app.api import chat
from app.schemas.chat import ChatRequest, ChatResponse


class GuestTests(unittest.IsolatedAsyncioTestCase):
    async def test_existing_guest_session_rejected_before_db_or_model_without_credential(self):
        with patch.object(chat, "agent_chat", new_callable=AsyncMock) as agent:
            db = MagicMock()
            with self.assertRaises(HTTPException) as failure:
                await chat.send_chat(ChatRequest(session_id=71, content="hello"), 0, db)
            self.assertEqual(failure.exception.status_code, 403)
            agent.assert_not_awaited()
            self.assertEqual(db.mock_calls, [])

    async def test_new_guest_gets_token_and_can_continue_only_own_session(self):
        with patch.object(chat.session_service, "create_session", AsyncMock(return_value=SimpleNamespace(id=71))), \
                patch.object(chat, "agent_chat", AsyncMock(side_effect=lambda *args: ChatResponse(session_id=args[1], answer="ok"))):
            result = await chat.send_chat(ChatRequest(content="hello"), 0, MagicMock())
            token = result.data["guest_token"]
            self.assertTrue(token)
            response = await chat.send_chat(ChatRequest(session_id=71, guest_token=token, content="continue"), 0, MagicMock())
            self.assertEqual(response.data["guest_token"], token)
            for wrong in (None, token[:-1] + ("a" if token[-1] != "a" else "b")):
                with self.assertRaises(HTTPException):
                    guest_session.require_token(71, wrong)
            with self.assertRaises(HTTPException):
                guest_session.require_token(72, token)

    async def test_expired_guest_token_is_rejected(self):
        with patch.object(guest_session.time, "time", return_value=100):
            token = guest_session.issue_token(71)
        with patch.object(guest_session.time, "time", return_value=100 + guest_session.TOKEN_TTL):
            with self.assertRaises(HTTPException):
                guest_session.require_token(71, token)

    async def test_authenticated_chat_keeps_existing_owner_check_path(self):
        with patch.object(chat, "agent_chat", AsyncMock(return_value=ChatResponse(session_id=71, answer="ok"))) as agent:
            await chat.send_chat(ChatRequest(session_id=71, content="hello"), 8, MagicMock())
            self.assertEqual(agent.await_args.args[2], 8)


class ProducerTests(unittest.TestCase):
    def test_database_disconnect_requeues_consumed_log(self):
        from sqlalchemy.exc import OperationalError
        manager = mq.MQManager()
        manager.register_handler(mq.LOG_QUEUE, lambda payload: None)
        channel = MagicMock()
        future = MagicMock()
        future.result.side_effect = OperationalError("insert", {}, OSError("disconnected"))
        with patch.object(mq.asyncio, "run_coroutine_threadsafe", return_value=future):
            manager._make_callback(mq.LOG_QUEUE, channel)(channel, SimpleNamespace(delivery_tag=1), None, b'{}')
        channel.basic_nack.assert_called_once_with(1, requeue=True)
        channel.basic_ack.assert_not_called()

    def test_confirm_loss_reconnects_with_same_message_and_does_not_drop_next(self):
        manager = mq.MQManager()
        manager.healthy = True
        self.assertTrue(manager.publish(mq.LOG_EXCHANGE, mq.LOG_ROUTING_KEY, {"n": 1}))
        self.assertTrue(manager.publish(mq.LOG_EXCHANGE, mq.LOG_ROUTING_KEY, {"n": 2}))
        attempts = []
        connections = []

        def connection(_):
            channel = MagicMock()
            def publish(**kwargs):
                attempts.append(kwargs)
                if len(attempts) == 1:
                    raise OSError("broker accepted but confirm connection lost")
                if len(attempts) == 3:
                    manager._stop_event.set()
            channel.basic_publish.side_effect = publish
            conn = SimpleNamespace(channel=lambda: channel, is_open=True, close=MagicMock())
            connections.append((conn, channel))
            return conn

        with patch.object(mq.pika, "BlockingConnection", side_effect=connection), \
                patch.object(manager._stop_event, "wait", return_value=False):
            manager._producer_loop()
        self.assertEqual(len(attempts), 3)
        self.assertEqual(attempts[0]["body"], attempts[1]["body"])
        self.assertEqual(attempts[0]["properties"].message_id, attempts[1]["properties"].message_id)
        self.assertNotEqual(attempts[1]["properties"].message_id, attempts[2]["properties"].message_id)
        self.assertTrue(all(a["mandatory"] for a in attempts))
        for conn, channel in connections:
            channel.confirm_delivery.assert_called_once()
            conn.close.assert_called_once()
        self.assertIsNone(manager._pending)
        self.assertEqual(manager._send_queue.unfinished_tasks, 0)
        self.assertFalse(manager.healthy)

    def test_rejected_publish_leaves_pending_for_next_connection(self):
        manager = mq.MQManager()
        manager.healthy = True
        manager.publish("exchange", "route", {"x": 1})
        ch = MagicMock()
        ch.basic_publish.side_effect = mq.pika.exceptions.NackError([])
        conn = SimpleNamespace(channel=lambda: ch, is_open=True, close=MagicMock())
        with patch.object(mq.pika, "BlockingConnection", return_value=conn), \
                patch.object(manager._stop_event, "wait", side_effect=lambda _: manager._stop_event.set()):
            manager._producer_loop()
        self.assertEqual(manager._pending["payload"], {"x": 1})
        self.assertFalse(manager.healthy)


class AsyncSessionAdapter:
    """真实 SQLite SQL/唯一键，仅把同步 Session 方法包装为 async 测试接口。"""
    def __init__(self, session):
        self.session = session

    def add_all(self, rows): self.session.add_all(rows)
    async def commit(self): self.session.commit()
    async def rollback(self): self.session.rollback()
    async def execute(self, statement): return self.session.execute(statement)


class MessageTests(unittest.IsolatedAsyncioTestCase):
    async def test_duplicate_delivery_inserts_one_pair(self):
        engine = create_engine("sqlite://")
        AgentMessage.__table__.create(engine)
        try:
            with Session(engine) as session:
                db = AsyncSessionAdapter(session)
                payload = {"session_id": 71, "user_content": "q", "assistant_content": "a",
                           "user_message_id": 101, "assistant_message_id": 102}
                await message_service._direct_insert(db, payload)
                await message_service._direct_insert(db, payload)
                saved = session.scalars(select(AgentMessage).order_by(AgentMessage.id)).all()
                self.assertEqual([(m.id, m.role, m.content) for m in saved], [(101, "user", "q"), (102, "assistant", "a")])
                payload["user_content"] = "different message with colliding IDs"
                with self.assertRaises(IntegrityError):
                    await message_service._direct_insert(db, payload)
        finally:
            engine.dispose()

    async def test_partial_key_collision_is_not_reported_as_success(self):
        engine = create_engine("sqlite://")
        AgentMessage.__table__.create(engine)
        try:
            with Session(engine) as session:
                session.add(AgentMessage(id=101, session_id=71, role="user", content="existing"))
                session.commit()
                with self.assertRaises(IntegrityError):
                    await message_service._direct_insert(AsyncSessionAdapter(session), {
                        "session_id": 71, "user_content": "q", "assistant_content": "a",
                        "user_message_id": 101, "assistant_message_id": 102})
                self.assertEqual(len(session.scalars(select(AgentMessage)).all()), 1)
        finally:
            engine.dispose()

    async def test_fallback_uses_same_preallocated_ids_as_publisher(self):
        db = MagicMock()
        with patch.object(message_service.mq_manager, "publish", return_value=False) as publish, \
                patch.object(message_service, "_direct_insert", new_callable=AsyncMock) as insert:
            await message_service.persist_messages(db, 71, "q", "a", None)
            envelope = publish.call_args.args[2]
            self.assertIs(envelope, insert.await_args.args[1])
            self.assertNotEqual(envelope["user_message_id"], envelope["assistant_message_id"])


if __name__ == "__main__":
    unittest.main()

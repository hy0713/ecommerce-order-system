"""离线回归：工具记录序列化和建表重试；所有模型/业务 I/O 均打桩。"""
import asyncio
import json
import sys
import unittest
from contextlib import ExitStack
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import AsyncMock, MagicMock, patch

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from app.agent import agent_core
from app.main import _schema_retry_loop


class RefactorTest(unittest.IsolatedAsyncioTestCase):
    async def test_response_and_archive_have_same_tool_calls(self):
        action = SimpleNamespace(tool="query_product_stock", tool_input={"product_name": "手机"})
        executor = SimpleNamespace(ainvoke=AsyncMock(return_value={
            "output": "answer", "intermediate_steps": [(action, "stock")]}))
        with ExitStack() as stack:
            for name in ("get_session", "update_title"):
                stack.enter_context(patch.object(agent_core.session_service, name, new_callable=AsyncMock))
            stack.enter_context(patch.object(agent_core.message_service, "read_context", AsyncMock(return_value=[])))
            stack.enter_context(patch.object(agent_core.message_service, "write_context", new_callable=AsyncMock))
            persist = stack.enter_context(patch.object(agent_core.message_service, "persist_messages", new_callable=AsyncMock))
            stack.enter_context(patch.object(agent_core.embedding_service, "embed_query", return_value=[]))
            stack.enter_context(patch.object(agent_core, "hybrid_search", return_value=[]))
            stack.enter_context(patch.object(agent_core, "get_enabled_tools", AsyncMock(return_value=[])))
            stack.enter_context(patch.object(agent_core, "get_executor", return_value=executor))
            response = await agent_core.chat(MagicMock(), 7, 1, "库存", "test-token")
            archived = json.loads(persist.await_args.args[-1])
            self.assertEqual(archived, [call.model_dump() for call in response.tool_calls])
            self.assertEqual(archived[0]["input"], {"product_name": "手机"})
            self.assertIsNone(agent_core.ecom_token_ctx.get())

    async def test_background_retry_reuses_schema_initialization_until_success(self):
        import app.main as main
        from app.database import mysql
        from app.agent import tools

        calls = 0

        async def ensure():
            nonlocal calls
            calls += 1
            main._schema_ready = calls == 2
            return main._schema_ready

        session = MagicMock()
        session.__aenter__ = AsyncMock(return_value=MagicMock())
        session.__aexit__ = AsyncMock(return_value=False)
        with patch.object(main, "_schema_ready", False), \
                patch.object(main, "_ensure_schema", side_effect=ensure), \
                patch.object(asyncio, "sleep", new_callable=AsyncMock), \
                patch.object(mysql, "AsyncSessionLocal", return_value=session), \
                patch.object(tools, "seed_tool_configs", new_callable=AsyncMock) as seed:
            await _schema_retry_loop()
            self.assertEqual(calls, 2)
            seed.assert_awaited_once()


if __name__ == "__main__":
    unittest.main()

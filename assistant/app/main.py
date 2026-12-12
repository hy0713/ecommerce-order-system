"""FastAPI lifecycle for the optional customer service process."""
import asyncio
import logging
import os
import secrets
from contextlib import asynccontextmanager, suppress

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse
from sqlalchemy import text

from app.api import chat, knowledge, session, tool
from app.common.exceptions import register_exception_handlers
from app.common.result import Result
from app.config import get_settings
from app.database import mysql
from app.database.models import Base
from app.database.mq import DOC_QUEUE, LOG_QUEUE, mq_manager
from app.database.redis import redis_client

log = logging.getLogger(__name__)
_schema_ready = False


async def _ensure_schema() -> bool:
    global _schema_ready
    try:
        async with mysql.engine.begin() as conn:
            await conn.run_sync(Base.metadata.create_all)
    except Exception:
        log.exception("MySQL schema not ready")
        return False
    _schema_ready = True
    return True


async def _schema_retry_loop():
    from app.agent.tools import seed_tool_configs
    while True:
        if await _ensure_schema():
            try:
                async with mysql.AsyncSessionLocal() as db:
                    await seed_tool_configs(db)
                return
            except Exception:
                log.exception("Tool configuration not ready")
        await asyncio.sleep(15)


async def _ensure_search():
    from app.agent.rag.vector_store import ensure_index
    try:
        await redis_client.ping()
        await asyncio.to_thread(ensure_index)
    except Exception:
        log.exception("Knowledge search unavailable")


@asynccontextmanager
async def lifecycle(app: FastAPI):
    from app.agent.tools.ecom_client import ecom_client
    from app.services.knowledge_service import mq_doc_handler
    from app.services.message_service import mq_log_handler

    if not os.environ.get("INTERNAL_TOKEN"):
        raise RuntimeError("Set INTERNAL_TOKEN to the same value as the gateway")
    get_settings().files_dir.mkdir(exist_ok=True, parents=True)
    mq_manager.register_handler(DOC_QUEUE, mq_doc_handler)
    mq_manager.register_handler(LOG_QUEUE, mq_log_handler)
    tasks = [asyncio.create_task(_schema_retry_loop()), asyncio.create_task(_ensure_search())]
    try:
        await asyncio.wait(tasks, timeout=5)
        mq_manager.start(asyncio.get_running_loop())
        yield
    finally:
        for task in tasks:
            task.cancel()
        await asyncio.gather(*tasks, return_exceptions=True)
        mq_manager.stop()
        await ecom_client.aclose()
        await redis_client.aclose()
        await mysql.engine.dispose()


app = FastAPI(title="拾单客服", lifespan=lifecycle)
register_exception_handlers(app)
for module in (chat, session, knowledge, tool):
    app.include_router(module.router)


@app.middleware("http")
async def gateway_only(request: Request, next_handler):
    secret = os.getenv("INTERNAL_TOKEN")
    # The lifespan requires a key. Standalone router unit tests run without lifespan.
    supplied = request.headers.get("X-Internal-Token", "")
    if secret and not secrets.compare_digest(secret.encode(), supplied.encode()):
        return JSONResponse(Result.fail("仅接受网关请求", 403).model_dump(), status_code=403)
    return await next_handler(request)


@app.get("/api/agent/health")
async def health():
    db = cache = False
    with suppress(Exception):
        async with mysql.engine.connect() as conn:
            await conn.execute(text("SELECT 1"))
            db = True
    with suppress(Exception):
        cache = bool(await redis_client.ping())
    return Result.ok(dict(service="ecommerce-agent-python", mysql=db, schemaReady=_schema_ready,
                          redis=cache, rabbitmq=mq_manager.healthy, llm_model=get_settings().llm_model,
                          healthy=bool(db and cache and mq_manager.healthy and _schema_ready)))

"""Keep retrieval, model calls and persistence independent."""
import asyncio
import json
import logging
import os
from functools import lru_cache

from langchain.agents import AgentExecutor, create_openai_tools_agent
from langchain_core.prompts import ChatPromptTemplate, MessagesPlaceholder
from langchain_openai import ChatOpenAI
from sqlalchemy.ext.asyncio import AsyncSession

from app.agent.prompt import SYSTEM_PROMPT, build_history_block, build_knowledge_block, build_user_input
from app.agent.rag.embedding_service import embedding_service
from app.agent.rag.vector_store import hybrid_search
from app.agent.tools import get_enabled_tools
from app.agent.tools.order_tools import ecom_token_ctx
from app.config import get_settings
from app.schemas.chat import ChatResponse, ToolCallInfo
from app.services import message_service, session_service

log = logging.getLogger(__name__)
settings = get_settings()
FALLBACK_ANSWER = "抱歉，我暂时无法回答这个问题，请稍后再试。"


@lru_cache(maxsize=1)
def get_llm():
    if os.getenv("SHOP_VERIFY") == "1" or not settings.llm_api_key:
        raise RuntimeError("LLM_API_KEY is not configured")
    return ChatOpenAI(model=settings.llm_model, base_url=settings.llm_base_url,
                      api_key=settings.llm_api_key, temperature=settings.llm_temperature,
                      max_tokens=settings.llm_max_tokens, timeout=settings.llm_timeout,
                      max_retries=settings.llm_max_retries)


def get_executor(tools):
    prompt = ChatPromptTemplate.from_messages([
        ("system", SYSTEM_PROMPT), ("human", "{input}"), MessagesPlaceholder("agent_scratchpad")
    ])
    return AgentExecutor(agent=create_openai_tools_agent(get_llm(), tools, prompt),
                         tools=tools, max_iterations=4, return_intermediate_steps=True,
                         handle_parsing_errors="请根据已知信息回答。")


def retrieve(content):
    try:
        vector = embedding_service.embed_query(content)
        return hybrid_search(content, vector, settings.rag_top_k, settings.rag_min_score)
    except Exception:
        log.warning("Knowledge search failed")
        return []


async def answer(db, session_id, content, credential):
    token = ecom_token_ctx.set(credential)
    try:
        executor = get_executor(await get_enabled_tools(db))
        history, hits = await asyncio.gather(message_service.read_context(session_id),
                                             asyncio.to_thread(retrieve, content))
        prompt = build_user_input(content, knowledge_block=build_knowledge_block(hits),
                                  history_block=build_history_block(history))
        result = await executor.ainvoke({"input": prompt})
        calls = [ToolCallInfo(tool=step.tool, input=step.tool_input)
                 for step, _ in result.get("intermediate_steps") or []]
        return str(result.get("output") or "").strip() or FALLBACK_ANSWER, calls
    except Exception as failure:
        log.warning("Assistant unavailable (%s)", type(failure).__name__)
        return FALLBACK_ANSWER, []
    finally:
        ecom_token_ctx.reset(token)


async def chat(db: AsyncSession, session_id: int, user_id: int, content: str,
               ecom_token: str | None) -> ChatResponse:
    await session_service.get_session(db, session_id, user_id)
    await session_service.update_title(db, session_id, content)
    reply, calls = await answer(db, session_id, content, ecom_token)
    trace = json.dumps([c.model_dump() for c in calls], ensure_ascii=False) if calls else None
    for role, message in (("user", content), ("assistant", reply)):
        await message_service.write_context(session_id, role, message)
    await message_service.persist_messages(db, session_id, content, reply, trace)
    return ChatResponse(session_id=session_id, answer=reply, tool_calls=calls)

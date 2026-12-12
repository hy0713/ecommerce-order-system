from fastapi import APIRouter, Depends
from sqlalchemy.ext.asyncio import AsyncSession

from app.agent.agent_core import chat as agent_chat
from app.common.identity import optional_user_id
from app.common.guest_session import issue_token, require_token
from app.common.result import Result
from app.database.mysql import get_db
from app.schemas.chat import ChatRequest
from app.services import session_service

router = APIRouter(prefix="/api/agent/chat", tags=["客服"])


@router.post("")
async def send_chat(body: ChatRequest, user_id: int = Depends(optional_user_id),
                    db: AsyncSession = Depends(get_db)):
    sid = body.session_id
    guest = user_id == 0
    if sid is None:
        sid = (await session_service.create_session(db, user_id, "新会话")).id
        credential = issue_token(sid) if guest else None
    elif guest:
        require_token(sid, body.guest_token)
        credential = body.guest_token
    else:
        credential = None
    response = await agent_chat(db, sid, user_id, body.content, None if guest else body.ecom_token)
    response.guest_token = credential
    return Result.ok(response.model_dump())

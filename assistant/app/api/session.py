from typing import Annotated

from fastapi import APIRouter, Depends
from sqlalchemy.ext.asyncio import AsyncSession

from app.common.identity import required_user_id
from app.common.result import Result
from app.database.mysql import get_db
from app.schemas.session import SessionCreate
from app.services import session_service as sessions

router = APIRouter(prefix="/api/agent/session", tags=["会话"])
Owner = Annotated[int, Depends(required_user_id)]
Database = Annotated[AsyncSession, Depends(get_db)]


@router.get("/list")
async def history(owner: Owner, db: Database):
    return Result.ok(await sessions.list_sessions(db, owner))


@router.post("/create")
async def create(body: SessionCreate, owner: Owner, db: Database):
    return Result.ok(await sessions.create_session(db, owner, body.title))


@router.delete("/delete/{session_id}")
async def remove(session_id: int, owner: Owner, db: Database):
    await sessions.delete_session(db, session_id, owner)
    return Result.ok()


@router.get("/{session_id}/messages")
async def messages(session_id: int, owner: Owner, db: Database):
    return Result.ok(await sessions.list_messages(db, session_id, owner))

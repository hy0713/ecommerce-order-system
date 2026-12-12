from fastapi import APIRouter, Depends
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.common.exceptions import BusinessException, ParamException
from app.common.identity import required_admin
from app.common.result import Result
from app.database.models import AgentToolConfig
from app.database.mysql import get_db
from app.schemas.tool import ToolStatusUpdate, ToolVO

router = APIRouter(prefix="/api/agent/tool", tags=["工具"], dependencies=[Depends(required_admin)])


@router.get("/list")
async def tools(db: AsyncSession = Depends(get_db)):
    rows = await db.scalars(select(AgentToolConfig).order_by(AgentToolConfig.id))
    return Result.ok([ToolVO.model_validate(row, from_attributes=True) for row in rows])


@router.put("/status/{tool_id}")
async def toggle(tool_id: int, body: ToolStatusUpdate, db: AsyncSession = Depends(get_db)):
    if body.status not in (0, 1):
        raise ParamException("状态仅支持 0 或 1")
    tool = await db.get(AgentToolConfig, tool_id)
    if tool is None:
        raise BusinessException("工具不存在", code=404)
    tool.status = body.status
    await db.commit()
    return Result.ok()

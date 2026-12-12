"""Document uploads are bounded and written off the asyncio event loop."""
import asyncio
from pathlib import Path

from fastapi import APIRouter, Depends, File, UploadFile
from sqlalchemy.ext.asyncio import AsyncSession

from app.agent.rag.document_processor import is_allowed
from app.common.exceptions import ParamException
from app.common.identity import required_admin
from app.common.result import Result
from app.common.utils.snowflake import snowflake
from app.config import get_settings
from app.database.mysql import get_db
from app.services import knowledge_service

router = APIRouter(prefix="/api/agent/knowledge", tags=["知识库"], dependencies=[Depends(required_admin)])


def store(source, path: Path, maximum: int):
    with path.open("xb") as destination:
        try:
            while chunk := source.read(256 * 1024):
                if destination.tell() + len(chunk) > maximum:
                    raise ParamException("文档超过上传上限")
                destination.write(chunk)
            if not destination.tell():
                raise ParamException("不能上传空文件")
        except Exception:
            destination.close()
            path.unlink(missing_ok=True)
            raise


@router.post("/upload")
async def upload(file: UploadFile = File(...), db: AsyncSession = Depends(get_db)):
    title = file.filename or ""
    if not is_allowed(title):
        raise ParamException("仅支持 pdf、docx、txt 和 md")
    config = get_settings()
    suffix = title.rsplit(".", 1)[-1].lower()
    path = config.files_dir / f"{snowflake.next_id()}.{suffix}"
    await asyncio.to_thread(store, file.file, path, config.upload_max_mb * 1024**2)
    key = await knowledge_service.create_document(db, title, suffix, path)
    return Result.ok({"doc_id": str(key)})


@router.get("/list")
async def documents(page_num: int = 1, page_size: int = 10, db: AsyncSession = Depends(get_db)):
    return Result.ok(await knowledge_service.list_documents(db, page_num, page_size))


@router.delete("/delete/{doc_id}")
async def remove(doc_id: int, db: AsyncSession = Depends(get_db)):
    await knowledge_service.delete_document(db, doc_id)
    return Result.ok()

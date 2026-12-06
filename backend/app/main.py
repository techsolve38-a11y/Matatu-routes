import logging

from fastapi import FastAPI

from .config import get_settings
from .db import Base, init_engine
from .routers import me, public


def create_app(database_url: str | None = None, create_schema: bool = False) -> FastAPI:
    logging.basicConfig(level=logging.INFO)
    engine = init_engine(database_url)
    if create_schema:
        # Development and tests only; production schema changes should go through migrations.
        Base.metadata.create_all(engine)
    app = FastAPI(title="Destination Alert API", version="0.1.0")
    app.include_router(public.router)
    app.include_router(me.router)
    return app


def factory() -> FastAPI:
    """Entry point for `uvicorn app.main:factory --factory` (no DB connection at import time)."""
    return create_app(create_schema=get_settings().create_schema)

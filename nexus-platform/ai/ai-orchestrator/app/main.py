import logging
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI
from temporalio.client import Client

from app.config import get_settings
from app.feature_flags import FeatureFlagEvaluator
from app.incidents.consumer import IncidentEventConsumer
from app.rag.retriever import HybridRetriever
from app.routes.investigate import router as investigate_router

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    settings = get_settings()
    flags = FeatureFlagEvaluator(settings)
    await flags.startup()
    temporal_client = await Client.connect(settings.temporal_address)
    app.state.settings = settings
    app.state.flags = flags
    app.state.temporal_client = temporal_client

    try:
        HybridRetriever(settings).ensure_collection()
    except Exception:
        logger.exception("Milvus collection bootstrap failed")

    consumer: IncidentEventConsumer | None = None
    if settings.incident_consumer_enabled:
        consumer = IncidentEventConsumer(settings, temporal_client, flags)
        await consumer.start()
    app.state.incident_consumer = consumer
    try:
        yield
    finally:
        if consumer:
            await consumer.stop()


app = FastAPI(title="NexusObserver AI Orchestrator", lifespan=lifespan)
app.include_router(investigate_router)


@app.get("/health")
async def health() -> dict[str, str]:
    return {"status": "ok", "service": "ai-orchestrator"}

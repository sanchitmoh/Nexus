import logging
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI

from app.config import get_settings
from app.consumer import VectorIndexerConsumer
from app.embedder import ProxyEmbedder
from app.milvus_client import SpanEmbeddingStore
from app.stats import IndexerStats

logging.basicConfig(level=logging.INFO)


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    settings = get_settings()
    stats = IndexerStats()
    store = SpanEmbeddingStore(settings)
    store.ensure_collection()
    consumer = VectorIndexerConsumer(settings, stats, ProxyEmbedder(settings), store)
    app.state.settings = settings
    app.state.stats = stats
    app.state.store = store
    app.state.consumer = consumer
    await consumer.start()
    try:
        yield
    finally:
        await consumer.stop()


app = FastAPI(title="NexusObserver Vector Indexer", lifespan=lifespan)


@app.get("/health")
async def health() -> dict[str, str]:
    return {"status": "ok", "service": "vector-indexer"}


@app.get("/cost-validation")
async def cost_validation() -> dict[str, float | int | bool]:
    settings = app.state.settings
    stats = app.state.stats
    return stats.snapshot(settings.reduction_target)


@app.post("/tenants/{tenant_id}/partition")
async def precreate_tenant_partition(tenant_id: str) -> dict[str, str]:
    app.state.store.precreate_tenant_partition(tenant_id)
    return {"status": "ok", "tenantId": tenant_id}

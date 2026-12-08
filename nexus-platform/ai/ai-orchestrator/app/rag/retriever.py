import asyncio
import logging
from typing import Any

from app.config import Settings, get_settings
from app.rag.embedder import ProxyEmbedder

logger = logging.getLogger(__name__)


class HybridRetriever:
    def __init__(self, settings: Settings | None = None, embedder: ProxyEmbedder | None = None) -> None:
        self._settings = settings or get_settings()
        self._embedder = embedder or ProxyEmbedder(self._settings)

    async def retrieve(self, tenant_id: str, query: str, limit: int = 8) -> list[dict[str, Any]]:
        embedding = await self._embedder.embed(query)
        return await asyncio.to_thread(self._search, tenant_id, query, embedding, limit)

    def ensure_collection(self) -> None:
        try:
            from pymilvus import DataType, Function, FunctionType, MilvusClient
        except Exception:
            logger.exception("pymilvus import failed")
            return

        client = MilvusClient(uri=self._settings.milvus_uri)
        if client.has_collection(self._settings.milvus_collection):
            return

        schema = client.create_schema(auto_id=False, enable_dynamic_field=True)
        schema.add_field("span_id", DataType.VARCHAR, is_primary=True, max_length=128)
        schema.add_field("tenant_id", DataType.VARCHAR, max_length=128, is_partition_key=True)
        schema.add_field("service_name", DataType.VARCHAR, max_length=256)
        schema.add_field("error_message", DataType.VARCHAR, max_length=8192, enable_analyzer=True)
        schema.add_field("embedding", DataType.FLOAT_VECTOR, dim=self._settings.embedding_dimensions)
        schema.add_field("sparse_embedding", DataType.SPARSE_FLOAT_VECTOR)
        schema.add_function(
            Function(
                name="error_message_bm25",
                input_field_names=["error_message"],
                output_field_names=["sparse_embedding"],
                function_type=FunctionType.BM25,
            )
        )

        index_params = client.prepare_index_params()
        index_params.add_index(
            field_name="embedding",
            index_type="HNSW",
            metric_type="COSINE",
            params={"M": 16, "efConstruction": 128},
        )
        index_params.add_index(
            field_name="sparse_embedding",
            index_type="SPARSE_INVERTED_INDEX",
            metric_type="BM25",
        )
        client.create_collection(
            collection_name=self._settings.milvus_collection,
            schema=schema,
            index_params=index_params,
        )

    def _search(self, tenant_id: str, query: str, embedding: list[float], limit: int) -> list[dict[str, Any]]:
        try:
            from pymilvus import AnnSearchRequest, MilvusClient, RRFRanker
        except Exception:
            logger.exception("pymilvus import failed")
            return []

        self.ensure_collection()
        client = MilvusClient(uri=self._settings.milvus_uri)
        expr = f'tenant_id == "{tenant_id.replace(chr(34), chr(92) + chr(34))}"'
        dense_request = AnnSearchRequest(
            data=[embedding],
            anns_field="embedding",
            param={"metric_type": "COSINE", "params": {"ef": 64}},
            limit=limit,
            expr=expr,
        )
        sparse_request = AnnSearchRequest(
            data=[query],
            anns_field="sparse_embedding",
            param={"metric_type": "BM25"},
            limit=limit,
            expr=expr,
        )
        try:
            results = client.hybrid_search(
                collection_name=self._settings.milvus_collection,
                reqs=[dense_request, sparse_request],
                ranker=RRFRanker(60),
                limit=limit,
                output_fields=["span_id", "tenant_id", "service_name", "error_message"],
            )
        except Exception:
            logger.exception("Milvus hybrid search failed")
            return []

        hits = results[0] if results else []
        return [
            {
                "span_id": hit.get("entity", {}).get("span_id"),
                "tenant_id": hit.get("entity", {}).get("tenant_id"),
                "service_name": hit.get("entity", {}).get("service_name"),
                "error_message": hit.get("entity", {}).get("error_message"),
                "score": hit.get("distance"),
            }
            for hit in hits
        ]

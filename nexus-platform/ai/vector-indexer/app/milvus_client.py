import logging
import re

from app.config import Settings, get_settings
from app.models import SpanEmbeddingCandidate

logger = logging.getLogger(__name__)


class SpanEmbeddingStore:
    def __init__(self, settings: Settings | None = None) -> None:
        self._settings = settings or get_settings()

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

    def precreate_tenant_partition(self, tenant_id: str) -> None:
        try:
            from pymilvus import MilvusClient
            from pymilvus.exceptions import MilvusException
        except ImportError:
            logger.exception("pymilvus import failed")
            return

        client = MilvusClient(uri=self._settings.milvus_uri)
        partition_name = self._partition_name(tenant_id)
        try:
            if not client.has_partition(self._settings.milvus_collection, partition_name):
                client.create_partition(self._settings.milvus_collection, partition_name)
        except (MilvusException, RuntimeError, ValueError, OSError):
            logger.info("Milvus partition key manages tenant partition=%s", partition_name)

    def upsert(self, candidate: SpanEmbeddingCandidate, embedding: list[float]) -> None:
        try:
            from pymilvus import MilvusClient
        except Exception:
            logger.exception("pymilvus import failed")
            return

        self.ensure_collection()
        self.precreate_tenant_partition(candidate.tenant_id)
        client = MilvusClient(uri=self._settings.milvus_uri)
        row = {
            "span_id": candidate.span_id,
            "tenant_id": candidate.tenant_id,
            "service_name": candidate.service_name,
            "error_message": candidate.error_message or candidate.text,
            "embedding": embedding,
            "duration_nanos": candidate.duration_nanos,
            "status_code": candidate.status_code,
            "anomaly_score": candidate.anomaly_score,
            "sampling_decision": candidate.sampling_decision,
        }
        try:
            client.upsert(collection_name=self._settings.milvus_collection, data=[row])
        except AttributeError:
            client.insert(collection_name=self._settings.milvus_collection, data=[row])

    @staticmethod
    def _partition_name(tenant_id: str) -> str:
        normalized = re.sub(r"[^a-zA-Z0-9_]", "_", tenant_id)[:48].strip("_")
        return f"tenant_{normalized or 'unknown'}"

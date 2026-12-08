import asyncio
import json
import logging
import sys
from pathlib import Path
from typing import Any

from aiokafka import AIOKafkaConsumer

from app.config import Settings
from app.embedder import ProxyEmbedder
from app.milvus_client import SpanEmbeddingStore
from app.models import SpanEmbeddingCandidate
from app.stats import IndexerStats

logger = logging.getLogger(__name__)

GENERATED_PATH = Path(__file__).resolve().parent / "generated"
if GENERATED_PATH.exists():
    sys.path.insert(0, str(GENERATED_PATH))

try:
    from nexus.ingestion.v1 import telemetry_pb2
except ImportError:
    telemetry_pb2 = None


class VectorIndexerConsumer:
    def __init__(
        self,
        settings: Settings,
        stats: IndexerStats,
        embedder: ProxyEmbedder,
        store: SpanEmbeddingStore,
    ) -> None:
        self._settings = settings
        self._stats = stats
        self._embedder = embedder
        self._store = store
        self._task: asyncio.Task[None] | None = None
        self._consumer: AIOKafkaConsumer | None = None

    async def start(self) -> None:
        self._task = asyncio.create_task(self._run(), name="vector-indexer-consumer")

    async def stop(self) -> None:
        if self._task:
            self._task.cancel()
            await asyncio.gather(self._task, return_exceptions=True)
        if self._consumer:
            await self._consumer.stop()

    async def _run(self) -> None:
        self._consumer = AIOKafkaConsumer(
            self._settings.anomaly_scored_topic,
            bootstrap_servers=self._settings.kafka_bootstrap_servers,
            group_id=self._settings.consumer_group,
            auto_offset_reset="earliest",
            enable_auto_commit=True,
        )
        await self._consumer.start()
        logger.info("Consuming %s for span embeddings", self._settings.anomaly_scored_topic)
        try:
            async for message in self._consumer:
                await self._handle(message.value)
        except asyncio.CancelledError:
            raise
        except Exception:
            logger.exception("vector indexer consumer crashed")
            raise

    async def _handle(self, payload: bytes) -> None:
        candidate = _decode_candidate(payload)
        if candidate is None:
            self._stats.decode_errors += 1
            return
        self._stats.spans_seen += 1
        if candidate.sampling_decision != "RECORD_AND_SAMPLE":
            self._stats.skipped_unsampled += 1
            return
        if not _is_high_value(candidate, self._settings.slow_zscore_threshold):
            self._stats.skipped_low_value += 1
            return
        embedding = await self._embedder.embed(candidate.text)
        await asyncio.to_thread(self._store.upsert, candidate, embedding)
        self._stats.embedded += 1


def _is_high_value(candidate: SpanEmbeddingCandidate, slow_zscore_threshold: float) -> bool:
    if candidate.status_code.upper().endswith("ERROR"):
        return True
    if candidate.anomaly_score >= slow_zscore_threshold:
        return True
    return "slow" in candidate.error_message.lower()


def _decode_candidate(payload: bytes) -> SpanEmbeddingCandidate | None:
    json_candidate = _decode_json_candidate(payload)
    if json_candidate is not None:
        return json_candidate
    return _decode_protobuf_candidate(payload)


def _decode_json_candidate(payload: bytes) -> SpanEmbeddingCandidate | None:
    try:
        value = json.loads(payload.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError):
        return None
    source = value.get("sourceEvent") or value.get("source_event") or value
    attributes = dict(source.get("attributes") or {})
    resource_attributes = dict(source.get("resourceAttributes") or source.get("resource_attributes") or {})
    sampling_decision = _sampling_decision(attributes, resource_attributes, value.get("dimensions") or {})
    span_id = str(source.get("spanId") or source.get("span_id") or value.get("sourceEventId") or value.get("source_event_id") or "")
    return SpanEmbeddingCandidate(
        span_id=span_id,
        tenant_id=str(value.get("tenantId") or value.get("tenant_id") or source.get("tenantId") or ""),
        service_name=str(value.get("serviceName") or value.get("service_name") or source.get("serviceName") or ""),
        error_message=str(source.get("statusMessage") or source.get("status_message") or value.get("reason") or ""),
        duration_nanos=int(source.get("durationNanos") or source.get("duration_nanos") or 0),
        status_code=str(source.get("statusCode") or source.get("status_code") or ""),
        sampling_decision=sampling_decision,
        anomaly_score=float(value.get("score") or 0.0),
        attributes=attributes,
        resource_attributes=resource_attributes,
    )


def _decode_protobuf_candidate(payload: bytes) -> SpanEmbeddingCandidate | None:
    if telemetry_pb2 is None:
        return None
    try:
        message = telemetry_pb2.AnomalyScoredRecord()
        message.ParseFromString(_strip_confluent_protobuf_header(payload))
        if not message.HasField("source_event") or not message.source_event.HasField("span"):
            return None
        span = message.source_event.span
        attributes = dict(span.attributes)
        resource_attributes = dict(span.resource_attributes)
        dimensions = dict(message.dimensions)
        sampling_decision = _sampling_decision(attributes, resource_attributes, dimensions)
        return SpanEmbeddingCandidate(
            span_id=span.trace.span_id or message.source_event_id or message.metadata.event_id,
            tenant_id=message.tenant.tenant_id,
            service_name=message.tenant.service_name,
            error_message=span.status_message or message.reason,
            duration_nanos=int(span.duration_nanos),
            status_code=telemetry_pb2.SpanStatusCode.Name(span.status_code),
            sampling_decision=sampling_decision,
            anomaly_score=float(message.score),
            attributes=attributes,
            resource_attributes=resource_attributes,
        )
    except Exception:
        logger.exception("Failed to decode anomaly protobuf payload")
        return None


def _strip_confluent_protobuf_header(payload: bytes) -> bytes:
    if len(payload) < 6 or payload[0] != 0:
        return payload
    position = 5
    if payload[position] == 0:
        return payload[position + 1 :]
    length, position = _read_varint(payload, position)
    for _ in range(length):
        _, position = _read_varint(payload, position)
    return payload[position:]


def _read_varint(payload: bytes, position: int) -> tuple[int, int]:
    shift = 0
    value = 0
    while position < len(payload):
        byte = payload[position]
        position += 1
        value |= (byte & 0x7F) << shift
        if not byte & 0x80:
            return value, position
        shift += 7
    return value, position


def _sampling_decision(*maps: dict[str, Any]) -> str:
    for item in maps:
        for key in ("sampling_decision", "otel.sampling_decision", "samplingDecision"):
            if key in item:
                return str(item[key])
    return ""

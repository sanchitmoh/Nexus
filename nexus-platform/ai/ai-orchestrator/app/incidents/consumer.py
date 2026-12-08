import asyncio
import json
import logging
from typing import Any

from aiokafka import AIOKafkaConsumer
from temporalio.exceptions import WorkflowAlreadyStartedError

from app.config import Settings
from app.contracts import InvestigationInput
from app.feature_flags import FeatureFlagEvaluator
from app.routes.investigate import workflow_id_for
from app.temporal.workflows import InvestigationWorkflow

logger = logging.getLogger(__name__)


class IncidentEventConsumer:
    def __init__(self, settings: Settings, temporal_client: Any, flags: FeatureFlagEvaluator) -> None:
        self._settings = settings
        self._temporal_client = temporal_client
        self._flags = flags
        self._task: asyncio.Task[None] | None = None
        self._consumer: AIOKafkaConsumer | None = None

    async def start(self) -> None:
        self._task = asyncio.create_task(self._run(), name="incident-events-consumer")

    async def stop(self) -> None:
        if self._task:
            self._task.cancel()
            await asyncio.gather(self._task, return_exceptions=True)
        if self._consumer:
            await self._consumer.stop()

    async def _run(self) -> None:
        self._consumer = AIOKafkaConsumer(
            self._settings.incident_events_topic,
            bootstrap_servers=self._settings.kafka_bootstrap_servers,
            group_id=self._settings.incident_consumer_group,
            auto_offset_reset="earliest",
            enable_auto_commit=True,
        )
        await self._consumer.start()
        logger.info("Consuming %s for AI investigations", self._settings.incident_events_topic)
        try:
            async for message in self._consumer:
                await self._handle_message(message.value)
        except asyncio.CancelledError:
            raise
        except (RuntimeError, OSError, ValueError) as e:
            logger.exception("incident event consumer crashed: %s", e)
            raise

    async def _handle_message(self, payload: bytes) -> None:
        try:
            event = json.loads(payload.decode("utf-8"))
        except (json.JSONDecodeError, UnicodeDecodeError):
            logger.warning("Skipping non-JSON incident event")
            return

        investigation = _incident_from_event(event)
        decision = await self._flags.evaluate_dispatch(investigation)
        if not decision.dispatch:
            logger.info("Skipping investigation incident_id=%s reason=%s", investigation.incident_id, decision.reason)
            return
        investigation.model_override = decision.model_override
        investigation.audit_backend = decision.audit_backend
        investigation.correlation_enabled = decision.correlation_enabled
        try:
            await self._temporal_client.start_workflow(
                InvestigationWorkflow.run,
                investigation,
                id=workflow_id_for(investigation),
                task_queue=self._settings.temporal_task_queue,
            )
            logger.info("Queued AI investigation incident_id=%s", investigation.incident_id)
        except WorkflowAlreadyStartedError:
            logger.info("AI investigation already queued incident_id=%s", investigation.incident_id)


def _incident_from_event(event: dict[str, Any]) -> InvestigationInput:
    return InvestigationInput(
        incident_id=str(event.get("incidentId") or event.get("incident_id") or ""),
        tenant_id=str(event.get("tenantId") or event.get("tenant_id") or ""),
        primary_service=str(event.get("primaryService") or event.get("primary_service") or ""),
        alert_ids=list(event.get("alertIds") or event.get("alert_ids") or []),
        affected_services=list(event.get("affectedServices") or event.get("affected_services") or []),
        max_score=float(event.get("maxScore") or event.get("max_score") or 0.0),
        opened_at=str(event.get("openedAt") or event.get("opened_at") or ""),
        reason=str(event.get("reason") or ""),
        payload=event,
    )

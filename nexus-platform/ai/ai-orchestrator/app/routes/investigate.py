from typing import Any

from fastapi import APIRouter, Request, status
from pydantic import BaseModel, Field
from temporalio.exceptions import WorkflowAlreadyStartedError

from app.contracts import InvestigationInput
from app.temporal.workflows import InvestigationWorkflow

router = APIRouter(prefix="/v1", tags=["investigations"])


class InvestigationRequest(BaseModel):
    incident_id: str = Field(alias="incidentId")
    tenant_id: str = Field(alias="tenantId")
    primary_service: str = Field(default="", alias="primaryService")
    alert_ids: list[str] = Field(default_factory=list, alias="alertIds")
    affected_services: list[str] = Field(default_factory=list, alias="affectedServices")
    max_score: float = Field(default=0.0, alias="maxScore")
    opened_at: str = Field(default="", alias="openedAt")
    reason: str = ""
    payload: dict[str, Any] = Field(default_factory=dict)

    model_config = {"populate_by_name": True}


@router.post("/investigate", status_code=status.HTTP_202_ACCEPTED)
async def investigate(request: Request, body: InvestigationRequest) -> dict[str, Any]:
    settings = request.app.state.settings
    flags = request.app.state.flags
    temporal_client = request.app.state.temporal_client

    investigation = InvestigationInput(
        incident_id=body.incident_id,
        tenant_id=body.tenant_id,
        primary_service=body.primary_service,
        alert_ids=body.alert_ids,
        affected_services=body.affected_services,
        max_score=body.max_score,
        opened_at=body.opened_at,
        reason=body.reason,
        payload=body.payload,
    )
    decision = await flags.evaluate_dispatch(investigation)
    if not decision.dispatch:
        return {
            "status": "skipped",
            "reason": decision.reason,
            "samplingRate": decision.sampling_rate,
            "auditBackend": decision.audit_backend,
            "correlationEnabled": decision.correlation_enabled,
        }

    investigation.model_override = decision.model_override
    investigation.audit_backend = decision.audit_backend
    investigation.correlation_enabled = decision.correlation_enabled
    workflow_id = workflow_id_for(investigation)
    try:
        handle = await temporal_client.start_workflow(
            InvestigationWorkflow.run,
            investigation,
            id=workflow_id,
            task_queue=settings.temporal_task_queue,
        )
        return {
            "status": "queued",
            "workflowId": handle.id,
            "runId": getattr(handle, "run_id", None),
            "taskQueue": settings.temporal_task_queue,
            "modelOverride": decision.model_override,
        }
    except WorkflowAlreadyStartedError:
        return {
            "status": "already_queued",
            "workflowId": workflow_id,
            "taskQueue": settings.temporal_task_queue,
        }


def workflow_id_for(investigation: InvestigationInput) -> str:
    return f"ai-investigation-{investigation.tenant_id}-{investigation.incident_id}"

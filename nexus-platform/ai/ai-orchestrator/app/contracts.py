from dataclasses import dataclass, field
from typing import Any


@dataclass
class InvestigationInput:
    incident_id: str
    tenant_id: str
    primary_service: str
    alert_ids: list[str] = field(default_factory=list)
    affected_services: list[str] = field(default_factory=list)
    max_score: float = 0.0
    opened_at: str = ""
    reason: str = ""
    model_override: str | None = None
    audit_backend: str = "postgres"
    correlation_enabled: bool = True
    payload: dict[str, Any] = field(default_factory=dict)


@dataclass
class InvestigationContext:
    incident: InvestigationInput
    graph_context: dict[str, Any] = field(default_factory=dict)
    traces: list[dict[str, Any]] = field(default_factory=list)
    summary: str = ""


@dataclass
class Hypothesis:
    title: str
    confidence: float
    evidence: list[str] = field(default_factory=list)
    next_checks: list[str] = field(default_factory=list)


@dataclass
class HypothesisResult:
    incident_id: str
    hypotheses: list[Hypothesis] = field(default_factory=list)
    raw_response: str = ""


@dataclass
class RemediationResult:
    incident_id: str
    runbook: str
    retrieved_context: list[dict[str, Any]] = field(default_factory=list)
    model: str = "remediation"

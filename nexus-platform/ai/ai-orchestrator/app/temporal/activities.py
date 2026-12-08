import json
import logging
from dataclasses import asdict
from typing import Any

import httpx
from temporalio import activity

from app.config import get_settings
from app.contracts import (
    Hypothesis,
    HypothesisResult,
    InvestigationContext,
    InvestigationInput,
    RemediationResult,
)
from app.llm.client import LiteLLMClient
from app.rag.retriever import HybridRetriever

logger = logging.getLogger(__name__)


@activity.defn(name="investigate")
async def investigate(investigation: InvestigationInput) -> InvestigationContext:
    settings = get_settings()
    activity.heartbeat({"step": "start", "incident_id": investigation.incident_id})
    graph_context = await _query_graph(settings.code_graph_url, investigation)
    activity.heartbeat({"step": "graph_context", "incident_id": investigation.incident_id})
    traces = _collect_trace_context(investigation)
    summary = (
        f"Incident {investigation.incident_id} affects "
        f"{', '.join(investigation.affected_services or [investigation.primary_service])}; "
        f"score={investigation.max_score:.2f}; reason={investigation.reason}"
    )
    activity.heartbeat({"step": "trace_context", "trace_count": len(traces)})
    return InvestigationContext(
        incident=investigation,
        graph_context=graph_context,
        traces=traces,
        summary=summary,
    )


@activity.defn(name="hypothesize")
async def hypothesize(context: InvestigationContext) -> HypothesisResult:
    client = LiteLLMClient()
    prompt = {
        "incident": asdict(context.incident),
        "summary": context.summary,
        "graph_context": context.graph_context,
        "traces": context.traces[:20],
    }
    content = await client.complete(
        "hypothesis",
        [
            {
                "role": "system",
                "content": (
                    "You rank incident hypotheses for SREs. Think through causal chains privately, "
                    "but return only compact JSON with hypotheses: title, confidence, evidence, next_checks."
                ),
            },
            {"role": "user", "content": json.dumps(prompt, sort_keys=True)},
        ],
        tenant_id=context.incident.tenant_id,
        model_override=context.incident.model_override,
        temperature=0.1,
        max_tokens=900,
    )
    return HypothesisResult(
        incident_id=context.incident.incident_id,
        hypotheses=_parse_hypotheses(content),
        raw_response=content,
    )


@activity.defn(name="remediate")
async def remediate(payload: dict[str, Any]) -> RemediationResult:
    context = _coerce_context(payload["context"])
    hypotheses = _coerce_hypotheses(payload["hypotheses"])
    activity.heartbeat({"step": "rag", "incident_id": context.incident.incident_id})
    retriever = HybridRetriever()
    query = " ".join(
        [
            context.incident.primary_service,
            context.incident.reason,
            " ".join(h.title for h in hypotheses.hypotheses),
        ]
    )
    retrieved = await retriever.retrieve(context.incident.tenant_id, query, limit=8)
    activity.heartbeat({"step": "llm_runbook", "rag_hits": len(retrieved)})
    client = LiteLLMClient()
    content = await client.complete(
        "remediation",
        [
            {
                "role": "system",
                "content": (
                    "You write concise production runbooks. Include impact, likely cause, checks, "
                    "safe remediation, rollback, and audit notes."
                ),
            },
            {
                "role": "user",
                "content": json.dumps(
                    {
                        "incident": asdict(context.incident),
                        "hypotheses": asdict(hypotheses),
                        "retrieved_context": retrieved,
                    },
                    sort_keys=True,
                ),
            },
        ],
        tenant_id=context.incident.tenant_id,
        model_override=context.incident.model_override,
        temperature=0.2,
        max_tokens=1600,
    )
    activity.heartbeat({"step": "done"})
    return RemediationResult(
        incident_id=context.incident.incident_id,
        runbook=content,
        retrieved_context=retrieved,
        model=context.incident.model_override or "remediation",
    )


async def _query_graph(code_graph_url: str, investigation: InvestigationInput) -> dict[str, Any]:
    if not code_graph_url:
        return {"status": "not_configured", "query": investigation.primary_service}
    try:
        async with httpx.AsyncClient(timeout=20) as client:
            response = await client.post(
                code_graph_url.rstrip("/") + "/semantic_search_nodes",
                json={
                    "query": " ".join([investigation.primary_service, investigation.reason]),
                    "tenant_id": investigation.tenant_id,
                    "limit": 10,
                },
            )
            response.raise_for_status()
            return response.json()
    except (httpx.HTTPError, httpx.TimeoutException, ValueError) as exc:
        logger.warning("code graph query failed: %s", exc)
        return {"status": "error", "message": str(exc)}


def _collect_trace_context(investigation: InvestigationInput) -> list[dict[str, Any]]:
    payload = investigation.payload or {}
    traces = payload.get("traces") or payload.get("spans") or []
    if isinstance(traces, list):
        return [trace for trace in traces if isinstance(trace, dict)]
    return []


def _parse_hypotheses(content: str) -> list[Hypothesis]:
    try:
        decoded = json.loads(_strip_json_fence(content))
        items = decoded.get("hypotheses", decoded if isinstance(decoded, list) else [])
    except (json.JSONDecodeError, ValueError, KeyError):
        items = []
    hypotheses: list[Hypothesis] = []
    for item in items[:5]:
        if not isinstance(item, dict):
            continue
        hypotheses.append(
            Hypothesis(
                title=str(item.get("title", "Unspecified hypothesis")),
                confidence=float(item.get("confidence", 0.0)),
                evidence=[str(value) for value in item.get("evidence", [])],
                next_checks=[str(value) for value in item.get("next_checks", item.get("nextChecks", []))],
            )
        )
    if hypotheses:
        return hypotheses
    return [
        Hypothesis(
            title="Insufficient structured evidence",
            confidence=0.2,
            evidence=[content[:500]],
            next_checks=["Inspect correlated spans and recent deploy events"],
        )
    ]


def _strip_json_fence(content: str) -> str:
    value = content.strip()
    if value.startswith("```"):
        value = value.split("\n", 1)[1]
    if value.endswith("```"):
        value = value.rsplit("```", 1)[0]
    return value.strip()


def _coerce_context(value: InvestigationContext | dict[str, Any]) -> InvestigationContext:
    if isinstance(value, InvestigationContext):
        return value
    incident = value.get("incident", {})
    if not isinstance(incident, InvestigationInput):
        incident = InvestigationInput(**incident)
    return InvestigationContext(
        incident=incident,
        graph_context=value.get("graph_context", {}),
        traces=value.get("traces", []),
        summary=value.get("summary", ""),
    )


def _coerce_hypotheses(value: HypothesisResult | dict[str, Any]) -> HypothesisResult:
    if isinstance(value, HypothesisResult):
        return value
    return HypothesisResult(
        incident_id=value.get("incident_id", ""),
        hypotheses=[Hypothesis(**item) for item in value.get("hypotheses", [])],
        raw_response=value.get("raw_response", ""),
    )

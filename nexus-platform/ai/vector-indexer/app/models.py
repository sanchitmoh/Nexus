from dataclasses import dataclass, field


@dataclass(frozen=True)
class SpanEmbeddingCandidate:
    span_id: str
    tenant_id: str
    service_name: str
    error_message: str
    duration_nanos: int
    status_code: str
    sampling_decision: str
    anomaly_score: float
    attributes: dict[str, str] = field(default_factory=dict)
    resource_attributes: dict[str, str] = field(default_factory=dict)

    @property
    def text(self) -> str:
        parts = [
            self.service_name,
            self.status_code,
            self.error_message,
            self.attributes.get("http.route", ""),
            self.attributes.get("exception.type", ""),
            self.attributes.get("exception.message", ""),
        ]
        return " ".join(part for part in parts if part).strip()

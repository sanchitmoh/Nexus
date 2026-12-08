from functools import lru_cache

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_prefix="AI_ORCHESTRATOR_",
        env_file=".env",
        extra="ignore",
    )

    app_name: str = "ai-orchestrator"
    temporal_address: str = "localhost:7233"
    temporal_task_queue: str = "ai-investigations"
    litellm_base_url: str = "http://litellm-proxy:4000"
    litellm_api_key: str = "sk-nexus-dev"
    milvus_uri: str = "http://localhost:19530"
    milvus_collection: str = "span_embeddings"
    redis_url: str = "redis://localhost:6379/0"
    kafka_bootstrap_servers: str = "localhost:9092"
    incident_events_topic: str = "incident.events"
    incident_consumer_group: str = "ai-orchestrator"
    incident_consumer_enabled: bool = True
    flagsmith_api_url: str = "http://localhost:8000/api/v1/"
    flagsmith_server_key: str = ""
    default_investigation_enabled: bool = True
    default_sampling_rate: float = Field(default=1.0, ge=0.0, le=1.0)
    default_audit_backend: str = "postgres"
    default_correlation_enabled: bool = True
    embedding_model: str = "text-embedding-3-small"
    embedding_dimensions: int = 768
    prompt_cache_ttl_seconds: int = 3600
    code_graph_url: str = ""

    @property
    def openai_base_url(self) -> str:
        base = self.litellm_base_url.rstrip("/")
        return base if base.endswith("/v1") else f"{base}/v1"


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    return Settings()

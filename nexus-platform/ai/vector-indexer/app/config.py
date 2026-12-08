from functools import lru_cache

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_prefix="VECTOR_INDEXER_",
        env_file=".env",
        extra="ignore",
    )

    kafka_bootstrap_servers: str = "localhost:9092"
    schema_registry_url: str = "http://localhost:8081"
    anomaly_scored_topic: str = "anomaly.scored"
    consumer_group: str = "vector-indexer"
    litellm_base_url: str = "http://litellm-proxy:4000"
    litellm_api_key: str = "sk-nexus-dev"
    embedding_model: str = "text-embedding-3-small"
    embedding_dimensions: int = 768
    redis_url: str = "redis://localhost:6379/1"
    prompt_cache_ttl_seconds: int = 3600
    milvus_uri: str = "http://localhost:19530"
    milvus_collection: str = "span_embeddings"
    slow_zscore_threshold: float = 3.0
    reduction_target: float = Field(default=0.999, ge=0.0, le=1.0)

    @property
    def openai_base_url(self) -> str:
        base = self.litellm_base_url.rstrip("/")
        return base if base.endswith("/v1") else f"{base}/v1"


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    return Settings()

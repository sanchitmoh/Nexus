import hashlib
import json

import httpx
from redis import asyncio as redis_async

from app.config import Settings, get_settings


class ProxyEmbedder:
    def __init__(self, settings: Settings | None = None) -> None:
        self._settings = settings or get_settings()
        self._redis = redis_async.from_url(self._settings.redis_url, decode_responses=True)

    async def embed(self, text: str) -> list[float]:
        normalized = " ".join(text.split())
        digest = hashlib.sha256(normalized.encode("utf-8")).hexdigest()
        cache_key = f"prompt-cache:embedding:{self._settings.embedding_model}:{digest}"
        cached = await self._redis.get(cache_key)
        if cached:
            return json.loads(cached)

        payload = {
            "model": self._settings.embedding_model,
            "input": normalized,
            "dimensions": self._settings.embedding_dimensions,
        }
        async with httpx.AsyncClient(timeout=60) as client:
            response = await client.post(
                f"{self._settings.openai_base_url}/embeddings",
                headers={"Authorization": f"Bearer {self._settings.litellm_api_key}"},
                json=payload,
            )
            response.raise_for_status()
            data = response.json()
        embedding = data["data"][0]["embedding"]
        await self._redis.set(cache_key, json.dumps(embedding), ex=self._settings.prompt_cache_ttl_seconds)
        return embedding

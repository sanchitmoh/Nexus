import hashlib
import json
import logging
from typing import Any

import httpx
from redis import asyncio as redis_async

from app.config import Settings, get_settings

logger = logging.getLogger(__name__)


class LiteLLMClient:
    def __init__(self, settings: Settings | None = None) -> None:
        self._settings = settings or get_settings()
        self._redis = redis_async.from_url(self._settings.redis_url, decode_responses=True)

    async def complete(
        self,
        model: str,
        messages: list[dict[str, str]],
        *,
        tenant_id: str,
        model_override: str | None = None,
        temperature: float = 0.2,
        max_tokens: int = 1200,
    ) -> str:
        selected_model = self._select_model(model, model_override)
        payload = {
            "model": selected_model,
            "messages": messages,
            "temperature": temperature,
            "max_tokens": max_tokens,
            "metadata": {"tenant_id": tenant_id},
        }
        cache_key = self._cache_key(payload)
        cached = await self._redis.get(cache_key)
        if cached:
            return cached

        async with httpx.AsyncClient(timeout=120) as client:
            response = await client.post(
                f"{self._settings.openai_base_url}/chat/completions",
                headers={"Authorization": f"Bearer {self._settings.litellm_api_key}"},
                json=payload,
            )
            response.raise_for_status()
            data = response.json()
        content = data["choices"][0]["message"]["content"]
        await self._redis.set(cache_key, content, ex=self._settings.prompt_cache_ttl_seconds)
        return content

    @staticmethod
    def _select_model(model: str, model_override: str | None) -> str:
        if not model_override:
            return model
        override = model_override.strip()
        if override.lower() in {"disabled", "off", "kill", "kill-switch"}:
            raise RuntimeError("LLM calls disabled by ai.model.override")
        return override

    @staticmethod
    def _cache_key(payload: dict[str, Any]) -> str:
        serialized = json.dumps(payload, sort_keys=True, separators=(",", ":"))
        digest = hashlib.sha256(serialized.encode("utf-8")).hexdigest()
        return f"prompt-cache:{digest}"

import asyncio
import hashlib
import logging
from dataclasses import dataclass
from typing import Any

from app.config import Settings
from app.contracts import InvestigationInput

logger = logging.getLogger(__name__)

FLAG_INVESTIGATION_ENABLED = "ai.investigation.enabled"
FLAG_MODEL_OVERRIDE = "ai.model.override"
FLAG_SAMPLING_RATE = "ai.sampling.rate"
FLAG_AUDIT_BACKEND = "audit.backend"
FLAG_CORRELATION_ENABLED = "correlation.enabled"


@dataclass(frozen=True)
class DispatchDecision:
    dispatch: bool
    reason: str
    sampling_rate: float
    model_override: str | None
    audit_backend: str
    correlation_enabled: bool


class FeatureFlagEvaluator:
    def __init__(self, settings: Settings) -> None:
        self._settings = settings
        self._flagsmith_client: Any | None = None
        self._openfeature_client: Any | None = None

    async def startup(self) -> None:
        self._init_openfeature_client()
        if not self._settings.flagsmith_server_key:
            logger.info("Flagsmith server key not configured; using OpenFeature defaults")
            return
        try:
            import flagsmith

            self._flagsmith_client = flagsmith.Flagsmith(
                environment_key=self._settings.flagsmith_server_key,
                api_url=self._settings.flagsmith_api_url,
            )
        except (ImportError, RuntimeError, ValueError) as e:
            logger.exception("Failed to initialise Flagsmith client: %s", e)

    def _init_openfeature_client(self) -> None:
        try:
            from openfeature import api as openfeature_api

            self._openfeature_client = openfeature_api.get_client()
        except (ImportError, RuntimeError) as e:
            logger.info("OpenFeature SDK unavailable; falling back to Flagsmith/direct defaults: %s", e)

    async def evaluate_dispatch(self, incident: InvestigationInput) -> DispatchDecision:
        enabled = await self.bool_value(
            FLAG_INVESTIGATION_ENABLED,
            self._settings.default_investigation_enabled,
            incident.tenant_id,
        )
        model_override = await self.string_value(FLAG_MODEL_OVERRIDE, "", incident.tenant_id)
        sampling_rate = await self.float_value(
            FLAG_SAMPLING_RATE,
            self._settings.default_sampling_rate,
            incident.tenant_id,
        )
        audit_backend = await self.string_value(
            FLAG_AUDIT_BACKEND,
            self._settings.default_audit_backend,
            incident.tenant_id,
        )
        correlation_enabled = await self.bool_value(
            FLAG_CORRELATION_ENABLED,
            self._settings.default_correlation_enabled,
            incident.tenant_id,
        )

        if not enabled:
            return DispatchDecision(False, "ai.investigation.enabled=false", sampling_rate, model_override or None, audit_backend, correlation_enabled)
        if model_override.lower() in {"disabled", "off", "kill", "kill-switch"}:
            return DispatchDecision(False, "ai.model.override kill-switch active", sampling_rate, model_override, audit_backend, correlation_enabled)
        if not self._sampled(incident.incident_id, incident.tenant_id, sampling_rate):
            return DispatchDecision(False, "ai.sampling.rate skipped incident", sampling_rate, model_override or None, audit_backend, correlation_enabled)
        return DispatchDecision(True, "dispatch", sampling_rate, model_override or None, audit_backend, correlation_enabled)

    async def bool_value(self, flag: str, default: bool, tenant_id: str) -> bool:
        value = await self._openfeature_value("get_boolean_value", flag, default, tenant_id)
        if value is not None:
            return bool(value)
        direct = await self._flagsmith_value(flag, tenant_id)
        if direct is None:
            return default
        if isinstance(direct, bool):
            return direct
        return str(direct).strip().lower() in {"1", "true", "yes", "on", "enabled"}

    async def string_value(self, flag: str, default: str, tenant_id: str) -> str:
        value = await self._openfeature_value("get_string_value", flag, default, tenant_id)
        if value is not None:
            return str(value)
        direct = await self._flagsmith_value(flag, tenant_id)
        return default if direct is None else str(direct)

    async def float_value(self, flag: str, default: float, tenant_id: str) -> float:
        value = await self._openfeature_value("get_float_value", flag, default, tenant_id)
        if value is None:
            value = await self._openfeature_value("get_number_value", flag, default, tenant_id)
        if value is None:
            value = await self._flagsmith_value(flag, tenant_id)
        try:
            return max(0.0, min(1.0, float(default if value is None else value)))
        except (TypeError, ValueError):
            return default

    async def _openfeature_value(self, method: str, flag: str, default: Any, tenant_id: str) -> Any | None:
        if self._openfeature_client is None:
            return None
        try:
            fn = getattr(self._openfeature_client, method)
            context = {"targeting_key": tenant_id, "tenant_id": tenant_id}
            return fn(flag, default, context)
        except (AttributeError, TypeError, ValueError):
            return None

    async def _flagsmith_value(self, flag: str, tenant_id: str) -> Any | None:
        if self._flagsmith_client is None:
            return None
        try:
            flags = await asyncio.to_thread(self._flagsmith_client.get_identity_flags, identifier=tenant_id)
            for accessor in ("get_feature_value", "get_value"):
                if hasattr(flags, accessor):
                    value = getattr(flags, accessor)(flag)
                    if value is not None:
                        return value
            if hasattr(flags, "is_feature_enabled") and flags.is_feature_enabled(flag):
                return True
            if hasattr(flags, "get_flag"):
                item = flags.get_flag(flag)
                if item is not None:
                    return getattr(item, "value", getattr(item, "enabled", None))
        except (AttributeError, TypeError, RuntimeError) as e:
            logger.exception("Flagsmith evaluation failed for %s tenant=%s: %s", flag, tenant_id, e)
        return None

    @staticmethod
    def _sampled(incident_id: str, tenant_id: str, rate: float) -> bool:
        if rate >= 1.0:
            return True
        if rate <= 0.0:
            return False
        digest = hashlib.sha256(f"{tenant_id}:{incident_id}".encode()).hexdigest()
        bucket = int(digest[:12], 16) / float(0xFFFFFFFFFFFF)
        return bucket < rate

from datetime import timedelta

from temporalio import workflow
from temporalio.common import RetryPolicy

with workflow.unsafe.imports_passed_through():
    from app.contracts import InvestigationInput, RemediationResult


@workflow.defn
class InvestigationWorkflow:
    @workflow.run
    async def run(self, investigation: InvestigationInput) -> RemediationResult:
        context = await workflow.execute_activity(
            "investigate",
            investigation,
            start_to_close_timeout=timedelta(minutes=5),
            heartbeat_timeout=timedelta(seconds=30),
            retry_policy=RetryPolicy(maximum_attempts=3),
        )
        hypotheses = await workflow.execute_activity(
            "hypothesize",
            context,
            start_to_close_timeout=timedelta(minutes=3),
            retry_policy=RetryPolicy(maximum_attempts=2),
        )
        return await workflow.execute_activity(
            "remediate",
            {"context": context, "hypotheses": hypotheses},
            start_to_close_timeout=timedelta(minutes=5),
            heartbeat_timeout=timedelta(seconds=30),
            retry_policy=RetryPolicy(maximum_attempts=3),
        )

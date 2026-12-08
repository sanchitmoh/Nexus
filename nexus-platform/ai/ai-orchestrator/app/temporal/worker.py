import logging

from temporalio.client import Client
from temporalio.worker import Worker

from app.config import get_settings
from app.temporal.activities import hypothesize, investigate, remediate
from app.temporal.workflows import InvestigationWorkflow

logger = logging.getLogger(__name__)


async def run_worker() -> None:
    settings = get_settings()
    client = await Client.connect(settings.temporal_address)
    worker = Worker(
        client,
        task_queue=settings.temporal_task_queue,
        workflows=[InvestigationWorkflow],
        activities=[investigate, hypothesize, remediate],
    )
    logger.info("Temporal worker registered task_queue=%s", settings.temporal_task_queue)
    await worker.run()

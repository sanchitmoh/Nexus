FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1

WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

COPY ai/ai-orchestrator/pyproject.toml ./pyproject.toml
COPY ai/ai-orchestrator/app ./app
COPY ai/ai-orchestrator/entrypoint.py ./entrypoint.py

RUN pip install --upgrade pip && pip install .

EXPOSE 8080

ENTRYPOINT ["python", "entrypoint.py"]
CMD ["api"]

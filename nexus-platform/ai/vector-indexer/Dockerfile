FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1

WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

COPY ai/vector-indexer/pyproject.toml ./pyproject.toml
COPY ai/vector-indexer/app ./app
COPY shared/shared-proto/src/main/proto ./shared-proto

RUN pip install --upgrade pip \
    && pip install . \
    && mkdir -p app/generated \
    && python -m grpc_tools.protoc \
      -I./shared-proto \
      --python_out=./app/generated \
      ./shared-proto/nexus/common/v1/common.proto \
      ./shared-proto/nexus/ingestion/v1/telemetry.proto

EXPOSE 8080

CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8080"]

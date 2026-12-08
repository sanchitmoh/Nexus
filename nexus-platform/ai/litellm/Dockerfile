FROM ghcr.io/berriai/litellm:main-latest

WORKDIR /app
COPY litellm_config.yaml /app/litellm_config.yaml

EXPOSE 4000

CMD ["--config", "/app/litellm_config.yaml", "--host", "0.0.0.0", "--port", "4000"]

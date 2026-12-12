# syntax=docker/dockerfile:1.7
# Multi-stage production Dockerfile for NexusObserver Spring Boot microservices.
# Build from nexus-platform/ context:
#   docker build -f docker/spring-service.Dockerfile --build-arg SERVICE_NAME=clickhouse-writer -t nexusobserver/clickhouse-writer:latest .

ARG JAVA_VERSION=21

FROM eclipse-temurin:${JAVA_VERSION}-jdk AS builder
ARG SERVICE_NAME
RUN test -n "${SERVICE_NAME}" || (echo "SERVICE_NAME build-arg is required" && exit 1)

WORKDIR /build

# Install maven (Debian-based builder ensures glibc is available for protoc-gen-grpc-java)
RUN apt-get update \
    && apt-get install -y --no-install-recommends maven \
    && rm -rf /var/lib/apt/lists/*

# Copy root POM and all Maven modules (required for Maven reactor resolution)
COPY pom.xml ./
COPY shared ./shared
COPY services ./services
COPY tools ./tools

# Package only the requested service and its required internal dependencies
# Retry up to 3 times if Maven Central rate limits us (HTTP 429)
RUN --mount=type=cache,target=/root/.m2 \
    for i in 1 2 3; do \
        mvn -B -ntp -pl "services/${SERVICE_NAME}" -am package -DskipTests \
        && cp "services/${SERVICE_NAME}/target/${SERVICE_NAME}-"*.jar /build/app.jar \
        && break || { \
            if [ $i -lt 3 ]; then \
                echo "Maven build failed (attempt $i/3), retrying in 30s..." >&2; \
                sleep 30; \
            else \
                echo "Maven build failed after 3 attempts" >&2; \
                exit 1; \
            fi; \
        }; \
    done

# Extract Spring Boot layers for optimal layer caching and fast startup
RUN java -Djarmode=tools -jar /build/app.jar extract --layers --destination /build/extracted

FROM eclipse-temurin:${JAVA_VERSION}-jre-alpine AS runtime
ARG SERVICE_NAME
ARG HTTP_PORT=8080
ARG VCS_REF=unknown
ARG BUILD_DATE=unknown

LABEL org.opencontainers.image.title="NexusObserver ${SERVICE_NAME}" \
      org.opencontainers.image.description="NexusObserver microservice: ${SERVICE_NAME}" \
      org.opencontainers.image.source="https://github.com/nexusobserver/NexusObserver" \
      org.opencontainers.image.revision="${VCS_REF}" \
      org.opencontainers.image.created="${BUILD_DATE}"

# Non-root user matching Helm securityContext (runAsUser: 1000)
RUN addgroup -g 1000 -S nexus && adduser -u 1000 -S nexus -G nexus \
    && apk add --no-cache curl

WORKDIR /app

COPY --from=builder --chown=nexus:nexus /build/extracted/dependencies/ ./
COPY --from=builder --chown=nexus:nexus /build/extracted/spring-boot-loader/ ./
COPY --from=builder --chown=nexus:nexus /build/extracted/snapshot-dependencies/ ./
COPY --from=builder --chown=nexus:nexus /build/extracted/application/ ./

USER 1000:1000

ENV SPRING_PROFILES_ACTIVE="production" \
    SERVER_PORT="${HTTP_PORT}" \
    JAVA_OPTS="-XX:+UseZGC -XX:+ZGenerational -XX:MaxRAMPercentage=75.0 -Djava.security.egd=file:/dev/./urandom"

EXPOSE ${HTTP_PORT} 4317 9090

HEALTHCHECK --interval=30s --timeout=5s --start-period=45s --retries=3 \
  CMD curl -fsS "http://localhost:${SERVER_PORT}/actuator/health" >/dev/null || exit 1

ENTRYPOINT ["sh", "-c", "exec java ${JAVA_OPTS} -jar app.jar"]

FROM eclipse-temurin:21-jre-alpine

LABEL org.opencontainers.image.title="NexusObserver Ingestion Gateway"
LABEL org.opencontainers.image.description="OTel-compatible gRPC telemetry ingestion service"

RUN addgroup -S nexus && adduser -S nexus -G nexus

WORKDIR /app

COPY target/ingestion-gateway-*.jar app.jar

RUN chown nexus:nexus app.jar

USER nexus

EXPOSE 8080 4317

ENTRYPOINT ["java", \
  "-XX:+UseZGC", \
  "-XX:MaxRAMPercentage=75.0", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "-jar", "app.jar"]

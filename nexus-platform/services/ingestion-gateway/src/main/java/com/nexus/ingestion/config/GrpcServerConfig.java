package com.nexus.ingestion.config;

import com.nexus.ingestion.grpc.TelemetryIngestionService;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.protobuf.services.ProtoReflectionService;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;

@Slf4j
@Configuration
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nexus.grpc", name = "enabled", havingValue = "true", matchIfMissing = true)
public class GrpcServerConfig {

    private final TelemetryIngestionService telemetryIngestionService;
    private final NexusIngestionProperties properties;

    private Server server;

    @Bean
    public ExecutorService grpcVirtualThreadExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    @EventListener(ContextRefreshedEvent.class)
    public void startGrpcServer() throws IOException {
        if (server != null) {
            return;
        }

        server = ServerBuilder.forPort(properties.getGrpc().getPort())
                .executor(grpcVirtualThreadExecutor())
                .addService(telemetryIngestionService)
                .addService(ProtoReflectionService.newInstance())
                .maxInboundMessageSize(16 * 1024 * 1024)
                .build()
                .start();

        log.info("gRPC server started on port {}", properties.getGrpc().getPort());
    }

    @PreDestroy
    public void stopGrpcServer() {
        if (server == null) {
            return;
        }

        log.info("Stopping gRPC server");
        server.shutdown();

        try {
            if (!server.awaitTermination(30, TimeUnit.SECONDS)) {
                log.warn("gRPC server did not terminate within 30 seconds; forcing shutdown");
                server.shutdownNow();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            server.shutdownNow();
        }
    }
}

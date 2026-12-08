package com.nexusobserver.tools.provisioner;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Main application class for the Tenant Provisioner service.
 * Handles automated provisioning of resources across all NexusObserver systems.
 */
@SpringBootApplication
@EnableAsync
public class TenantProvisionerApplication {

    public static void main(String[] args) {
        SpringApplication.run(TenantProvisionerApplication.class, args);
    }
}

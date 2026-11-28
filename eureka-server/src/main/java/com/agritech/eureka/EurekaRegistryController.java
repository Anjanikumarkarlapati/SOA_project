package com.agritech.eureka;

import com.netflix.appinfo.InstanceInfo;
import com.netflix.discovery.shared.Application;
import com.netflix.eureka.EurekaServerContext;
import com.netflix.eureka.EurekaServerContextHolder;
import com.netflix.eureka.registry.PeerAwareInstanceRegistry;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Exposes a lightweight JSON summary of the Eureka service registry for stack diagnostics.
 */
@RestController
public class EurekaRegistryController {

    private static final Map<String, List<String>> DEFAULT_FRONTEND_CLIENTS = Map.of(
            "AUTH-SERVICE", List.of("authApi"),
            "SENSOR-TELEMETRY-SERVICE", List.of("sensorApi", "telemetryApi"),
            "CROP-PROPERTY-FARM-SERVICE", List.of("cropApi", "propertyApi", "farmApi"),
            "IRRIGATION-VALVE-SERVICE", List.of("irrigationApi", "valveApi"),
            "CLIMATE-SERVICE", List.of("climateApi"),
            "RECOMMENDATION-SERVICE", List.of("recommendationApi"),
            "COMPANION-SERVICE", List.of("companionApi"),
            "API-GATEWAY", List.of("gateway")
    );

    public record InstanceSummary(
            String instanceId,
            String hostName,
            int port,
            String status,
            String homePageUrl) {}

    public record ApplicationSummary(
            String name,
            String displayName,
            List<String> frontendClients,
            List<InstanceSummary> instances) {}

    public record RegistrySummary(
            int totalApplications,
            int totalInstances,
            int upInstances,
            List<ApplicationSummary> applications) {}

    @GetMapping("/registry/summary")
    public RegistrySummary summary() {
        PeerAwareInstanceRegistry registry = resolveRegistry();
        if (registry == null) {
            return new RegistrySummary(0, 0, 0, List.of());
        }

        List<Application> sortedApps = registry.getSortedApplications();
        if (sortedApps == null || sortedApps.isEmpty()) {
            return new RegistrySummary(0, 0, 0, List.of());
        }

        List<ApplicationSummary> applications = new ArrayList<>(sortedApps.size());
        int totalInstances = 0;
        int upInstances = 0;

        for (Application app : sortedApps) {
            List<InstanceInfo> rawInstances = app.getInstances();
            List<InstanceSummary> instances = new ArrayList<>(rawInstances == null ? 0 : rawInstances.size());
            String displayName = null;
            List<String> frontendClients = List.of();
            if (rawInstances != null) {
                for (InstanceInfo info : rawInstances) {
                    totalInstances++;
                    InstanceInfo.InstanceStatus status = info.getStatus();
                    if (status == InstanceInfo.InstanceStatus.UP) {
                        upInstances++;
                    }
                    Map<String, String> meta = info.getMetadata();
                    if (meta != null) {
                        if (displayName == null && meta.get("display-name") != null && !meta.get("display-name").isBlank()) {
                            displayName = meta.get("display-name").trim();
                        }
                        if (frontendClients.isEmpty() && meta.get("frontend-clients") != null && !meta.get("frontend-clients").isBlank()) {
                            frontendClients = Arrays.stream(meta.get("frontend-clients").split(","))
                                    .map(String::trim)
                                    .filter(s -> !s.isEmpty())
                                    .toList();
                        }
                    }
                    instances.add(new InstanceSummary(
                            info.getInstanceId(),
                            info.getHostName(),
                            info.getPort(),
                            status != null ? status.name() : "UNKNOWN",
                            info.getHomePageUrl()));
                }
            }
            String appName = app.getName();
            if (displayName == null) {
                displayName = appName.toLowerCase();
            }
            if (frontendClients.isEmpty()) {
                frontendClients = DEFAULT_FRONTEND_CLIENTS.getOrDefault(appName.toUpperCase(), List.of());
            }
            applications.add(new ApplicationSummary(appName, displayName, frontendClients, List.copyOf(instances)));
        }

        return new RegistrySummary(applications.size(), totalInstances, upInstances, List.copyOf(applications));
    }

    private static PeerAwareInstanceRegistry resolveRegistry() {
        EurekaServerContextHolder holder = EurekaServerContextHolder.getInstance();
        if (holder == null) {
            return null;
        }
        EurekaServerContext context = holder.getServerContext();
        return context != null ? context.getRegistry() : null;
    }
}

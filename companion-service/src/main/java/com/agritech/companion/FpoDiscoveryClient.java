package com.agritech.companion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.*;

/**
 * East-West Eureka discovery client aggregating live parcel, sensor, and valve state
 * from crop-service, sensor-service, and irrigation-service. Degrades gracefully when peers are offline.
 */
@Component
public class FpoDiscoveryClient {

    private static final Logger log = LoggerFactory.getLogger(FpoDiscoveryClient.class);

    private final RestTemplate rest;

    public FpoDiscoveryClient(RestTemplate rest) {
        this.rest = rest;
    }

    public record FpoPeerSummary(List<Map<String, Object>> crops, List<Map<String, Object>> sensors,
                                 List<Map<String, Object>> valves, Map<String, String> peerStatus,
                                 boolean degraded) {}

    public FpoPeerSummary fetchPeerSummary(String farmScope) {
        Map<String, String> peerStatus = new LinkedHashMap<>();
        boolean degraded = false;

        List<Map<String, Object>> crops = fetchList("http://crop-property-farm-service/api/crops", farmScope, "crop-property-farm-service", peerStatus);
        if ("OFFLINE".equals(peerStatus.get("crop-property-farm-service"))) degraded = true;

        List<Map<String, Object>> sensors = fetchSensorList(farmScope, peerStatus);
        if ("OFFLINE".equals(peerStatus.get("sensor-telemetry-service"))) degraded = true;

        List<Map<String, Object>> valves = fetchList("http://irrigation-valve-service/api/valves", farmScope, "irrigation-valve-service", peerStatus);
        if ("OFFLINE".equals(peerStatus.get("irrigation-valve-service"))) degraded = true;

        return new FpoPeerSummary(crops, sensors, valves, peerStatus, degraded);
    }

    private List<Map<String, Object>> fetchList(String url, String farmScope, String serviceName,
                                                Map<String, String> peerStatus) {
        try {
            String target = farmScope == null ? url : url + "?farmId=" + farmScope;
            List<Map<String, Object>> body = rest.exchange(
                    target, HttpMethod.GET, null,
                    new ParameterizedTypeReference<List<Map<String, Object>>>() {}).getBody();
            peerStatus.put(serviceName, "UP");
            return filterByFarm(body, farmScope);
        } catch (Exception e) {
            log.warn("{} unavailable for FPO summary: {}", serviceName, e.getMessage());
            peerStatus.put(serviceName, "OFFLINE");
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> fetchSensorList(String farmScope, Map<String, String> peerStatus) {
        try {
            String target = farmScope == null
                    ? "http://sensor-telemetry-service/api/sensors"
                    : "http://sensor-telemetry-service/api/sensors?farmId=" + farmScope;
            Map<String, Object> body = rest.exchange(
                    target, HttpMethod.GET, null,
                    new ParameterizedTypeReference<Map<String, Object>>() {}).getBody();
            peerStatus.put("sensor-telemetry-service", "UP");
            if (body == null || !(body.get("content") instanceof List<?> rawList)) {
                return List.of();
            }
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Object item : rawList) {
                if (item instanceof Map<?, ?> m) {
                    rows.add((Map<String, Object>) m);
                }
            }
            return filterByFarm(rows, farmScope);
        } catch (Exception e) {
            log.warn("sensor-service unavailable for FPO summary: {}", e.getMessage());
            peerStatus.put("sensor-service", "OFFLINE");
            return List.of();
        }
    }

    private static List<Map<String, Object>> filterByFarm(List<Map<String, Object>> rows, String farmScope) {
        if (rows == null || rows.isEmpty()) return List.of();
        if (farmScope == null) return rows;
        return rows.stream()
                .filter(r -> farmScope.equals(String.valueOf(r.get("farmId"))))
                .toList();
    }
}

package com.agritech.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies gateway root listing and structured JSON 404 error responses. */
class GatewayHealthControllerTest {

    @Test
    void rootReturnsRunningStatusAndAllSevenServicesIncludingCompanion() {
        WebTestClient client = WebTestClient
                .bindToController(new GatewayHealthController(() -> Flux.empty()))
                .build();

        client.get().uri("/")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("running")
                .jsonPath("$.services.auth-service").isEqualTo("/api/auth/**")
                .jsonPath("$.services.sensor-telemetry-service").isEqualTo("/api/sensors/**, /api/telemetry/**")
                .jsonPath("$.services.crop-property-farm-service").isEqualTo("/api/crops/**, /api/farm/**")
                .jsonPath("$.services.climate-service").isEqualTo("/api/climate/**")
                .jsonPath("$.services.recommendation-service").isEqualTo("/api/recommendations/**")
                .jsonPath("$.services.irrigation-valve-service").isEqualTo("/api/irrigation/**, /api/valves/**")
                .jsonPath("$.services.companion-service").isEqualTo("/api/companion/**");
    }

    @Test
    void unknownRouteStillReturnsCleanJson404ViaGlobalErrorHandler() {
        GlobalErrorWebExceptionHandler handler = new GlobalErrorWebExceptionHandler();
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/does-not-exist"));
        handler.handle(exchange, new ResponseStatusException(HttpStatus.NOT_FOUND, "404 NOT_FOUND")).block();

        assertEquals(HttpStatus.NOT_FOUND, exchange.getResponse().getStatusCode());
        String body = exchange.getResponse().getBodyAsString().block();
        assertTrue(body != null && body.contains("\"status\":404"), "Expected JSON 404 status, got: " + body);
        assertTrue(body.contains("\"path\":\"/api/does-not-exist\""), "Expected path in JSON 404, got: " + body);
    }
}

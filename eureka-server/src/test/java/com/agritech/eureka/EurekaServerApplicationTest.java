package com.agritech.eureka;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EurekaServerApplicationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    @SuppressWarnings("unchecked")
    void actuatorHealthAndRegistrySummaryReturnOk() {
        ResponseEntity<Map> health = restTemplate.getForEntity("/actuator/health", Map.class);
        assertEquals(HttpStatus.OK, health.getStatusCode());
        assertNotNull(health.getBody());
        assertEquals("UP", health.getBody().get("status"));

        ResponseEntity<Map> summary = restTemplate.getForEntity("/registry/summary", Map.class);
        assertEquals(HttpStatus.OK, summary.getStatusCode());
        assertNotNull(summary.getBody());
        assertTrue(summary.getBody().containsKey("totalApplications"));
        assertTrue(summary.getBody().containsKey("totalInstances"));
        assertTrue(summary.getBody().containsKey("upInstances"));
        assertTrue(summary.getBody().containsKey("applications"));
    }
}

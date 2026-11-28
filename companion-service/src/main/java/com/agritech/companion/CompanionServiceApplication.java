package com.agritech.companion;

import com.agritech.common.InternalAuth;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

/**
 * Daily Kisan Companion microservice (:8088): Roznamcha ledger, PMFBY 72-hr locker,
 * Truth Shield verification, Mandi Break-Even, Govt Schemes/PMKSY, Preferences, and FPO summary.
 */
@SpringBootApplication(scanBasePackages = "com.agritech")
public class CompanionServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CompanionServiceApplication.class, args);
    }

    /**
     * Resolves peer services through Eureka with InternalAuth SERVICE signature and short timeouts
     * so offline peer services degrade gracefully without blocking companion endpoints.
     */
    @Bean
    @LoadBalanced
    RestTemplate restTemplate(RestTemplateBuilder builder, InternalAuth internalAuth) {
        return builder
                .additionalInterceptors(internalAuth.interceptor())
                .setConnectTimeout(Duration.ofSeconds(2))
                .setReadTimeout(Duration.ofSeconds(4))
                .build();
    }
}

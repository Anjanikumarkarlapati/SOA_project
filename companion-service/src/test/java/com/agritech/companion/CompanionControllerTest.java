package com.agritech.companion;

import com.agritech.common.CallerContext;
import com.agritech.common.InternalAuth;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Full-context HTTP + Flyway + Hibernate validation + InternalAuth + CallerContext tenant isolation test.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:companion-service-test;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "AGRITECH_INTERNAL_SECRET=companion-service-test-internal-secret-32c"
})
@AutoConfigureMockMvc
class CompanionControllerTest {

    @Autowired MockMvc mvc;
    @Autowired InternalAuth internalAuth;
    @Autowired RoznamchaRepository roznamchaRepo;
    @Autowired PmfbyEvidenceRepository pmfbyRepo;
    @Autowired TruthVerificationRepository truthRepo;
    @Autowired FarmerPreferenceRepository prefRepo;

    @MockBean FpoDiscoveryClient fpoClient;

    @BeforeEach
    void cleanDb() {
        roznamchaRepo.deleteAll();
        pmfbyRepo.deleteAll();
        truthRepo.deleteAll();
        prefRepo.deleteAll();
    }

    private MockHttpServletRequestBuilder signed(MockHttpServletRequestBuilder req,
                                                 String email, String role, String farmId) {
        long now = System.currentTimeMillis();
        req.header(CallerContext.EMAIL_HEADER, email);
        req.header(CallerContext.ROLE_HEADER, role);
        req.header(CallerContext.FARM_HEADER, farmId);
        req.header(InternalAuth.TIMESTAMP_HEADER, Long.toString(now));
        req.header(InternalAuth.SIGNATURE_HEADER, internalAuth.sign(email, role, farmId, now));
        return req;
    }

    @Test
    void rejectsRequestsWithoutGatewaySignature() throws Exception {
        mvc.perform(get("/api/companion/roznamcha")
                        .header(CallerContext.EMAIL_HEADER, "farmer@example.com")
                        .header(CallerContext.ROLE_HEADER, "FARMER")
                        .header(CallerContext.FARM_HEADER, "FARM-A"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("untrusted_caller"));
    }

    @Test
    void rejectsSignedCallerMissingEmailOrFarmScope() throws Exception {
        mvc.perform(signed(get("/api/companion/roznamcha"), "", "FARMER", "FARM-A"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("unauthorized"));

        mvc.perform(signed(get("/api/companion/roznamcha"), "farmer@example.com", "FARMER", ""))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("unauthorized"));
    }

    @Test
    void enforcesCrossTenant404IsolationOnRoznamchaAndPmfby() throws Exception {
        String rzJson = mvc.perform(signed(post("/api/companion/roznamcha"),
                        "owner-a@example.com", "FARMER", "FARM-A")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"category":"irrigation","title":"Morning drip","details":"Ran zone 1 for 20m"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.farmId").value("FARM-A"))
                .andExpect(jsonPath("$.signature").value(org.hamcrest.Matchers.startsWith("SIG-")))
                .andReturn().getResponse().getContentAsString();
        String entryId = new com.fasterxml.jackson.databind.ObjectMapper().readTree(rzJson).get("id").asText();

        // Farmer B cannot see Farmer A's entries or delete them (must return 404, not 403)
        mvc.perform(signed(get("/api/companion/roznamcha"), "owner-b@example.com", "FARMER", "FARM-B"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mvc.perform(signed(delete("/api/companion/roznamcha/" + entryId), "owner-b@example.com", "FARMER", "FARM-B"))
                .andExpect(status().isNotFound());

        // Farmer A deletes own entry cleanly
        mvc.perform(signed(delete("/api/companion/roznamcha/" + entryId), "owner-a@example.com", "FARMER", "FARM-A"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("deleted"));

        // PMFBY pack cross-tenant isolation
        String pmfbyJson = mvc.perform(signed(post("/api/companion/pmfby"),
                        "owner-a@example.com", "FARMER", "FARM-A")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cropName":"Paddy","lossCause":"Hailstorm","incidentAt":"%s",
                                 "latitude":20.46,"longitude":85.88,"mediaIds":["media-1","data:image/png;base64,bad"]}
                                """.formatted(Instant.now().minusSeconds(3600).toString())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mediaIds", hasSize(1)))
                .andExpect(jsonPath("$.mediaIds[0]").value("media-1"))
                .andExpect(jsonPath("$.deadlineStatus.expired").value(false))
                .andReturn().getResponse().getContentAsString();
        String packId = new com.fasterxml.jackson.databind.ObjectMapper().readTree(pmfbyJson).get("id").asText();

        mvc.perform(signed(delete("/api/companion/pmfby/" + packId), "owner-b@example.com", "FARMER", "FARM-B"))
                .andExpect(status().isNotFound());
    }

    @Test
    void pulseVerifyRejectsSsrfAndPersistsValidCheck() throws Exception {
        mvc.perform(signed(post("/api/companion/pulse/verify"), "a@example.com", "FARMER", "FARM-A")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"http://169.254.169.254/latest/meta-data\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("validation_error"));

        mvc.perform(signed(post("/api/companion/pulse/verify"), "a@example.com", "FARMER", "FARM-A")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://pmkisan.gov.in/\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.platform").value("gov"))
                .andExpect(jsonPath("$.tierLabel").value("VERIFIED_OFFICIAL"));

        mvc.perform(signed(get("/api/companion/pulse/history"), "a@example.com", "FARMER", "FARM-A"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void mandiSchemesPreferencesAndFpoSummaryEndpointsWork() throws Exception {
        when(fpoClient.fetchPeerSummary(any())).thenReturn(new FpoDiscoveryClient.FpoPeerSummary(
                List.of(Map.of("cropId", "CROP-1", "farmId", "FARM-A")),
                List.of(), List.of(),
                Map.of("crop-service", "UP", "sensor-service", "OFFLINE", "irrigation-service", "OFFLINE"),
                true));

        mvc.perform(signed(get("/api/companion/mandi?stateCode=OD&crop=Paddy"), "a@example.com", "FARMER", "FARM-A"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stateCode").value("OD"))
                .andExpect(jsonPath("$.rates[0].crop").value("Paddy"));

        mvc.perform(signed(post("/api/companion/mandi/break-even"), "a@example.com", "FARMER", "FARM-A")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inputCostPerAcre\":20000,\"expectedYieldQuintals\":20,\"modalPriceInr\":2500,\"transportPerQuintal\":100}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verdict").value("SELL_NOW"));

        mvc.perform(signed(post("/api/companion/schemes/pmksy-estimate"), "a@example.com", "FARMER", "FARM-A")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"landAcres\":2.0,\"farmerCategory\":\"small_marginal\",\"stateCode\":\"OD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.centralSharePercent").value(55))
                .andExpect(jsonPath("$.subsidyPercent").value(75));

        mvc.perform(signed(put("/api/companion/preferences"), "a@example.com", "FARMER", "FARM-A")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"farmerMode\":\"simple\",\"language\":\"or\",\"stateCode\":\"OD\",\"districtName\":\"Cuttack\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.languageCode").value("or"))
                .andExpect(jsonPath("$.language").value("or"));

        // Frontend outbox alias fields (eventType/summary/timestamp on Roznamcha, lat/lon/incidentIso on PMFBY)
        mvc.perform(signed(post("/api/companion/roznamcha"), "a@example.com", "FARMER", "FARM-A")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventType":"spray","title":"Neem spray","summary":"Applied 2%% neem oil","timestamp":"%s"}
                                """.formatted(Instant.now().toString())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.category").value("spray"))
                .andExpect(jsonPath("$.eventType").value("spray"))
                .andExpect(jsonPath("$.sig").value(org.hamcrest.Matchers.startsWith("SIG-")));

        mvc.perform(signed(get("/api/companion/fpo/summary"), "a@example.com", "FARMER", "FARM-A"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cropCount").value(1))
                .andExpect(jsonPath("$.totalCrops").value(1))
                .andExpect(jsonPath("$.degraded").value(true))
                .andExpect(jsonPath("$.degradedPeers", hasSize(2)));
    }
}

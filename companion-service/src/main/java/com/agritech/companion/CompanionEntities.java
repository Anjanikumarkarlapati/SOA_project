package com.agritech.companion;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/** JPA entities backed by Flyway V1__companion_schema.sql in schema companion_service. */
public final class CompanionEntities {
    private CompanionEntities() {}
}

@Entity
@Table(name = "roznamcha_entries")
class RoznamchaEntry {

    @Id
    @Column(length = 64)
    private String id;

    @Column(name = "farm_id", nullable = false, length = 64)
    private String farmId;

    @Column(name = "owner_email", nullable = false, length = 320)
    private String ownerEmail;

    @Column(nullable = false, length = 32)
    private String category;

    @Column(nullable = false, length = 160)
    private String title;

    @Column(nullable = false, length = 2000)
    private String details;

    @Column(name = "soil_moisture_pct")
    private Double soilMoisturePct;

    @Column(name = "rain_mm")
    private Double rainMm;

    @Column(name = "water_litres")
    private Double waterLitres;

    @Column(nullable = false, length = 80)
    private String signature;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected RoznamchaEntry() {}

    RoznamchaEntry(String id, String farmId, String ownerEmail, String category, String title, String details,
                   Double soilMoisturePct, Double rainMm, Double waterLitres, String signature,
                   Instant recordedAt, Instant createdAt) {
        this.id = id;
        this.farmId = farmId;
        this.ownerEmail = ownerEmail;
        this.category = category;
        this.title = title;
        this.details = details;
        this.soilMoisturePct = soilMoisturePct;
        this.rainMm = rainMm;
        this.waterLitres = waterLitres;
        this.signature = signature;
        this.recordedAt = recordedAt;
        this.createdAt = createdAt;
    }

    public String getId() { return id; }
    public String getFarmId() { return farmId; }
    public String getOwnerEmail() { return ownerEmail; }
    public String getCategory() { return category; }
    public String getTitle() { return title; }
    public String getDetails() { return details; }
    public Double getSoilMoisturePct() { return soilMoisturePct; }
    public Double getRainMm() { return rainMm; }
    public Double getWaterLitres() { return waterLitres; }
    public String getSignature() { return signature; }
    public Instant getRecordedAt() { return recordedAt; }
    public Instant getCreatedAt() { return createdAt; }
}

@Entity
@Table(name = "pmfby_evidence_packs")
class PmfbyEvidencePack {

    @Id
    @Column(length = 64)
    private String id;

    @Column(name = "farm_id", nullable = false, length = 64)
    private String farmId;

    @Column(name = "owner_email", nullable = false, length = 320)
    private String ownerEmail;

    @Column(name = "crop_name", nullable = false, length = 80)
    private String cropName;

    @Column(name = "loss_cause", nullable = false, length = 120)
    private String lossCause;

    @Column(name = "incident_at", nullable = false)
    private Instant incidentAt;

    @Column(name = "deadline_at", nullable = false)
    private Instant deadlineAt;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    @Column(name = "media_ids", nullable = false, length = 2000)
    private String mediaIds;

    @Column(length = 2000)
    private String notes;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected PmfbyEvidencePack() {}

    PmfbyEvidencePack(String id, String farmId, String ownerEmail, String cropName, String lossCause,
                      Instant incidentAt, Instant deadlineAt, double latitude, double longitude,
                      List<String> mediaIdList, String notes, Instant createdAt) {
        this.id = id;
        this.farmId = farmId;
        this.ownerEmail = ownerEmail;
        this.cropName = cropName;
        this.lossCause = lossCause;
        this.incidentAt = incidentAt;
        this.deadlineAt = deadlineAt;
        this.latitude = latitude;
        this.longitude = longitude;
        this.mediaIds = mediaIdList == null ? "" : String.join(",", mediaIdList);
        this.notes = notes;
        this.createdAt = createdAt;
    }

    public List<String> mediaIdList() {
        if (mediaIds == null || mediaIds.isBlank()) return List.of();
        return Arrays.stream(mediaIds.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
    }

    public String getId() { return id; }
    public String getFarmId() { return farmId; }
    public String getOwnerEmail() { return ownerEmail; }
    public String getCropName() { return cropName; }
    public String getLossCause() { return lossCause; }
    public Instant getIncidentAt() { return incidentAt; }
    public Instant getDeadlineAt() { return deadlineAt; }
    public double getLatitude() { return latitude; }
    public double getLongitude() { return longitude; }
    public String getMediaIds() { return mediaIds; }
    public String getNotes() { return notes; }
    public Instant getCreatedAt() { return createdAt; }
}

@Entity
@Table(name = "truth_verifications")
class TruthVerification {

    @Id
    @Column(length = 64)
    private String id;

    @Column(name = "farm_id", nullable = false, length = 64)
    private String farmId;

    @Column(name = "owner_email", nullable = false, length = 320)
    private String ownerEmail;

    @Column(name = "input_url", length = 1024)
    private String inputUrl;

    @Column(name = "input_text", length = 2000)
    private String inputText;

    @Column(nullable = false, length = 32)
    private String platform;

    @Column(name = "total_percent", nullable = false)
    private int totalPercent;

    @Column(name = "tier_label", nullable = false, length = 32)
    private String tierLabel;

    @Column(name = "official_govt", nullable = false)
    private int officialGovt;

    @Column(name = "cross_source", nullable = false)
    private int crossSource;

    @Column(nullable = false)
    private int recency;

    @Column(name = "ground_safety", nullable = false)
    private int groundSafety;

    @Column(name = "scam_risk", nullable = false)
    private boolean scamRisk;

    @Column(length = 2000)
    private String warnings;

    @Column(name = "verified_at", nullable = false)
    private Instant verifiedAt;

    protected TruthVerification() {}

    TruthVerification(String id, String farmId, String ownerEmail, String inputUrl, String inputText,
                      String platform, int totalPercent, String tierLabel, int officialGovt, int crossSource,
                      int recency, int groundSafety, boolean scamRisk, String warnings, Instant verifiedAt) {
        this.id = id;
        this.farmId = farmId;
        this.ownerEmail = ownerEmail;
        this.inputUrl = inputUrl;
        this.inputText = inputText;
        this.platform = platform;
        this.totalPercent = totalPercent;
        this.tierLabel = tierLabel;
        this.officialGovt = officialGovt;
        this.crossSource = crossSource;
        this.recency = recency;
        this.groundSafety = groundSafety;
        this.scamRisk = scamRisk;
        this.warnings = warnings;
        this.verifiedAt = verifiedAt;
    }

    public String getId() { return id; }
    public String getFarmId() { return farmId; }
    public String getOwnerEmail() { return ownerEmail; }
    public String getInputUrl() { return inputUrl; }
    public String getInputText() { return inputText; }
    public String getPlatform() { return platform; }
    public int getTotalPercent() { return totalPercent; }
    public String getTierLabel() { return tierLabel; }
    public int getOfficialGovt() { return officialGovt; }
    public int getCrossSource() { return crossSource; }
    public int getRecency() { return recency; }
    public int getGroundSafety() { return groundSafety; }
    public boolean isScamRisk() { return scamRisk; }
    public String getWarnings() { return warnings; }
    public Instant getVerifiedAt() { return verifiedAt; }
}

@Entity
@Table(name = "farmer_preferences")
class FarmerPreference {

    @Id
    @Column(name = "farm_id", length = 64)
    private String farmId;

    @Column(name = "owner_email", nullable = false, length = 320)
    private String ownerEmail;

    @Column(name = "farmer_mode", nullable = false, length = 16)
    private String farmerMode;

    @Column(name = "language_code", nullable = false, length = 12)
    private String languageCode;

    @Column(name = "state_code", nullable = false, length = 10)
    private String stateCode;

    @Column(name = "district_name", nullable = false, length = 80)
    private String districtName;

    @Column(name = "mandal_or_block", length = 80)
    private String mandalOrBlock;

    private Double latitude;
    private Double longitude;

    @Column(name = "input_cost_per_acre")
    private Double inputCostPerAcre;

    @Column(name = "expected_yield_quintals")
    private Double expectedYieldQuintals;

    @Column(name = "transport_per_quintal")
    private Double transportPerQuintal;

    @Column(name = "agristack_checklist_json", length = 2000)
    private String agristackChecklistJson;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected FarmerPreference() {}

    FarmerPreference(String farmId, String ownerEmail) {
        this.farmId = farmId;
        this.ownerEmail = ownerEmail;
        this.farmerMode = "simple";
        this.languageCode = "en";
        this.stateCode = "OD";
        this.districtName = "Cuttack";
        this.mandalOrBlock = "Sadar";
        this.agristackChecklistJson = "[]";
        this.updatedAt = Instant.now();
    }

    void update(String ownerEmail, String farmerMode, String languageCode, String stateCode,
                String districtName, String mandalOrBlock, Double latitude, Double longitude,
                Double inputCostPerAcre, Double expectedYieldQuintals, Double transportPerQuintal,
                String agristackChecklistJson) {
        this.ownerEmail = ownerEmail;
        if (farmerMode != null && !farmerMode.isBlank()) this.farmerMode = farmerMode.trim().toLowerCase();
        if (languageCode != null && !languageCode.isBlank()) this.languageCode = languageCode.trim().toLowerCase();
        if (stateCode != null && !stateCode.isBlank()) this.stateCode = stateCode.trim().toUpperCase();
        if (districtName != null && !districtName.isBlank()) this.districtName = districtName.trim();
        if (mandalOrBlock != null) this.mandalOrBlock = mandalOrBlock.trim();
        if (latitude != null) this.latitude = latitude;
        if (longitude != null) this.longitude = longitude;
        if (inputCostPerAcre != null) this.inputCostPerAcre = inputCostPerAcre;
        if (expectedYieldQuintals != null) this.expectedYieldQuintals = expectedYieldQuintals;
        if (transportPerQuintal != null) this.transportPerQuintal = transportPerQuintal;
        if (agristackChecklistJson != null) this.agristackChecklistJson = agristackChecklistJson;
        this.updatedAt = Instant.now();
    }

    public String getFarmId() { return farmId; }
    public String getOwnerEmail() { return ownerEmail; }
    public String getFarmerMode() { return farmerMode; }
    public String getLanguageCode() { return languageCode; }
    public String getStateCode() { return stateCode; }
    public String getDistrictName() { return districtName; }
    public String getMandalOrBlock() { return mandalOrBlock; }
    public Double getLatitude() { return latitude; }
    public Double getLongitude() { return longitude; }
    public Double getInputCostPerAcre() { return inputCostPerAcre; }
    public Double getExpectedYieldQuintals() { return expectedYieldQuintals; }
    public Double getTransportPerQuintal() { return transportPerQuintal; }
    public String getAgristackChecklistJson() { return agristackChecklistJson; }
    public Instant getUpdatedAt() { return updatedAt; }
}

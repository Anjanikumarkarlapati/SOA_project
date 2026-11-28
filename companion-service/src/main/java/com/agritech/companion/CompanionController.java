package com.agritech.companion;

import com.agritech.common.ApiException;
import com.agritech.common.CallerContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

/**
 * Daily Kisan Companion REST controller (`/api/companion`):
 * enforces gateway-signed CallerContext multi-tenant isolation on every endpoint.
 */
@RestController
@RequestMapping("/api/companion")
public class CompanionController {

    private final RoznamchaRepository roznamchaRepo;
    private final PmfbyEvidenceRepository pmfbyRepo;
    private final TruthVerificationRepository truthRepo;
    private final FarmerPreferenceRepository prefRepo;
    private final FpoDiscoveryClient fpoClient;

    public CompanionController(RoznamchaRepository roznamchaRepo,
                               PmfbyEvidenceRepository pmfbyRepo,
                               TruthVerificationRepository truthRepo,
                               FarmerPreferenceRepository prefRepo,
                               FpoDiscoveryClient fpoClient) {
        this.roznamchaRepo = roznamchaRepo;
        this.pmfbyRepo = pmfbyRepo;
        this.truthRepo = truthRepo;
        this.prefRepo = prefRepo;
        this.fpoClient = fpoClient;
    }

    private record Caller(String email, String farmId, boolean privileged) {}

    private static Caller requireCaller(HttpServletRequest req) {
        String email = CallerContext.email(req);
        if (email == null || email.isBlank()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Missing caller identity");
        }
        boolean privileged = CallerContext.isPrivileged(req);
        String farm = CallerContext.farmScope(req);
        if (!privileged && farm == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Missing tenant scope");
        }
        return new Caller(email.trim().toLowerCase(Locale.ROOT), farm, privileged);
    }

    private static String writeFarmId(Caller caller) {
        return caller.farmId() != null ? caller.farmId() : "FARM-001";
    }

    // ─── Roznamcha ────────────────────────────────────────────────────────────

    public record CreateRoznamchaRequest(
            @Size(max = 32) String category,
            @Size(max = 32) String eventType,
            @NotBlank @Size(max = 160) String title,
            @Size(max = 2000) String details,
            @Size(max = 2000) String summary,
            Double soilMoisturePct,
            Double rainMm,
            Double waterLitres,
            Instant recordedAt,
            Instant timestamp) {}

    public record RoznamchaView(
            String id, String entryId, String farmId, String ownerEmail,
            String category, String eventType, String title,
            String details, String summary,
            Double soilMoisturePct, Double rainMm, Double waterLitres,
            String signature, String sig,
            Instant recordedAt, Instant timestamp, Instant createdAt) {
        static RoznamchaView of(RoznamchaEntry e) {
            return new RoznamchaView(e.getId(), e.getId(), e.getFarmId(), e.getOwnerEmail(),
                    e.getCategory(), e.getCategory(), e.getTitle(), e.getDetails(), e.getDetails(),
                    e.getSoilMoisturePct(), e.getRainMm(), e.getWaterLitres(),
                    e.getSignature(), e.getSignature(), e.getRecordedAt(), e.getRecordedAt(), e.getCreatedAt());
        }
    }

    @GetMapping("/roznamcha")
    public List<RoznamchaView> listRoznamcha(@RequestParam(required = false) String farmId, HttpServletRequest http) {
        requireCaller(http);
        String scope = CallerContext.scopeListFilter(http, farmId);
        List<RoznamchaEntry> rows = scope == null
                ? roznamchaRepo.findAllByOrderByRecordedAtDesc()
                : roznamchaRepo.findByFarmIdOrderByRecordedAtDesc(scope);
        return rows.stream().map(RoznamchaView::of).toList();
    }

    @PostMapping("/roznamcha")
    @ResponseStatus(HttpStatus.CREATED)
    public RoznamchaView createRoznamcha(@Valid @RequestBody CreateRoznamchaRequest req, HttpServletRequest http) {
        Caller caller = requireCaller(http);
        String rawCategory = firstNonBlank(req.category(), req.eventType());
        String rawDetails = firstNonBlank(req.details(), req.summary());
        if (rawCategory == null) {
            throw ApiException.badRequest("category or eventType is required");
        }
        if (rawDetails == null) {
            throw ApiException.badRequest("details or summary is required");
        }
        String farmId = writeFarmId(caller);
        Instant now = Instant.now();
        Instant recordedAt = req.recordedAt() != null ? req.recordedAt()
                : (req.timestamp() != null ? req.timestamp() : now);
        String id = "RZ-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String category = rawCategory.trim().toLowerCase(Locale.ROOT);
        String title = req.title().trim();
        String details = rawDetails.trim();
        String sig = CompanionDomain.signRoznamcha(farmId, category, title + "|" + details, recordedAt);

        RoznamchaEntry saved = roznamchaRepo.save(new RoznamchaEntry(
                id, farmId, caller.email(), category, title, details,
                req.soilMoisturePct(), req.rainMm(), req.waterLitres(), sig, recordedAt, now));
        return RoznamchaView.of(saved);
    }

    @DeleteMapping("/roznamcha/{entryId}")
    public Map<String, String> deleteRoznamcha(@PathVariable String entryId, HttpServletRequest http) {
        requireCaller(http);
        RoznamchaEntry entry = roznamchaRepo.findById(entryId)
                .orElseThrow(() -> ApiException.notFound("Roznamcha entry", entryId));
        CallerContext.requireAccess(http, entry.getFarmId(), "Roznamcha entry", entryId);
        roznamchaRepo.delete(entry);
        return Map.of("status", "deleted", "entryId", entryId);
    }

    // ─── PMFBY 72-Hr Evidence Locker ──────────────────────────────────────────

    public record CreatePmfbyRequest(
            @NotBlank @Size(max = 80) String cropName,
            @NotBlank @Size(max = 120) String lossCause,
            Instant incidentAt,
            Instant incidentIso,
            Double latitude,
            Double longitude,
            Double lat,
            Double lon,
            List<String> mediaIds,
            @Size(max = 2000) String notes) {}

    public record PmfbyView(
            String id, String packId, String farmId, String ownerEmail, String cropName, String lossCause,
            Instant incidentAt, Instant incidentIso, Instant deadlineAt,
            double remainingHours, boolean urgent, boolean expired,
            double latitude, double longitude, double lat, double lon,
            List<String> mediaIds, String notes, Instant createdAt,
            CompanionDomain.PmfbyDeadlineStatus deadlineStatus) {
        static PmfbyView of(PmfbyEvidencePack p, Instant now) {
            CompanionDomain.PmfbyDeadlineStatus status = CompanionDomain.computePmfbyDeadline(p.getIncidentAt(), now);
            return new PmfbyView(p.getId(), p.getId(), p.getFarmId(), p.getOwnerEmail(), p.getCropName(),
                    p.getLossCause(), p.getIncidentAt(), p.getIncidentAt(), p.getDeadlineAt(),
                    status.remainingHours(), status.urgent(), status.expired(),
                    p.getLatitude(), p.getLongitude(), p.getLatitude(), p.getLongitude(),
                    p.mediaIdList(), p.getNotes(), p.getCreatedAt(), status);
        }
    }

    @GetMapping("/pmfby")
    public List<PmfbyView> listPmfby(@RequestParam(required = false) String farmId, HttpServletRequest http) {
        requireCaller(http);
        String scope = CallerContext.scopeListFilter(http, farmId);
        Instant now = Instant.now();
        List<PmfbyEvidencePack> rows = scope == null
                ? pmfbyRepo.findAllByOrderByCreatedAtDesc()
                : pmfbyRepo.findByFarmIdOrderByCreatedAtDesc(scope);
        return rows.stream().map(p -> PmfbyView.of(p, now)).toList();
    }

    @PostMapping("/pmfby")
    @ResponseStatus(HttpStatus.CREATED)
    public PmfbyView createPmfby(@Valid @RequestBody CreatePmfbyRequest req, HttpServletRequest http) {
        Caller caller = requireCaller(http);
        String farmId = writeFarmId(caller);
        double resolvedLat = req.latitude() != null ? req.latitude() : (req.lat() != null ? req.lat() : 0.0);
        double resolvedLon = req.longitude() != null ? req.longitude() : (req.lon() != null ? req.lon() : 0.0);
        if (!Double.isFinite(resolvedLat) || resolvedLat < -90 || resolvedLat > 90
                || !Double.isFinite(resolvedLon) || resolvedLon < -180 || resolvedLon > 180) {
            throw ApiException.badRequest("Invalid latitude or longitude coordinates");
        }
        List<String> cleanMedia = req.mediaIds() == null ? List.of() : req.mediaIds().stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(id -> !id.isEmpty() && !id.startsWith("data:"))
                .toList();

        Instant now = Instant.now();
        Instant incidentAt = req.incidentAt() != null ? req.incidentAt()
                : (req.incidentIso() != null ? req.incidentIso() : now);
        CompanionDomain.PmfbyDeadlineStatus status = CompanionDomain.computePmfbyDeadline(incidentAt, now);
        String id = "PMFBY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);

        PmfbyEvidencePack saved = pmfbyRepo.save(new PmfbyEvidencePack(
                id, farmId, caller.email(), req.cropName().trim(), req.lossCause().trim(),
                incidentAt, Instant.parse(status.deadlineIso()), resolvedLat, resolvedLon,
                cleanMedia, req.notes(), now));
        return PmfbyView.of(saved, now);
    }

    @DeleteMapping("/pmfby/{packId}")
    public Map<String, String> deletePmfby(@PathVariable String packId, HttpServletRequest http) {
        requireCaller(http);
        PmfbyEvidencePack pack = pmfbyRepo.findById(packId)
                .orElseThrow(() -> ApiException.notFound("PMFBY evidence pack", packId));
        CallerContext.requireAccess(http, pack.getFarmId(), "PMFBY evidence pack", packId);
        pmfbyRepo.delete(pack);
        return Map.of("status", "deleted", "packId", packId);
    }

    // ─── State Agri-Pulse & Truth Shield ──────────────────────────────────────

    public record VerifyPulseRequest(
            @Size(max = 1024) String url,
            @Size(max = 2000) String text) {}

    public record TruthVerificationView(
            String id, String farmId, String ownerEmail, String inputUrl, String url, String inputText,
            String platform, int totalPercent, String tierLabel,
            CompanionDomain.TruthScoreBreakdown breakdown, boolean scamRisk, boolean scamSignal,
            List<String> warnings, Instant verifiedAt) {
        static TruthVerificationView of(TruthVerification t) {
            List<String> warningList = (t.getWarnings() == null || t.getWarnings().isBlank())
                    ? List.of()
                    : Arrays.stream(t.getWarnings().split("\\|\\|")).toList();
            return new TruthVerificationView(
                    t.getId(), t.getFarmId(), t.getOwnerEmail(), t.getInputUrl(), t.getInputUrl(),
                    t.getInputText(), t.getPlatform(), t.getTotalPercent(), t.getTierLabel(),
                    new CompanionDomain.TruthScoreBreakdown(
                            t.getOfficialGovt(), t.getCrossSource(), t.getRecency(), t.getGroundSafety()),
                    t.isScamRisk(), t.isScamRisk(), warningList, t.getVerifiedAt());
        }
    }

    @GetMapping("/pulse/feed")
    public Map<String, Object> pulseFeed(@RequestParam(defaultValue = "OD") String stateCode,
                                         @RequestParam(required = false) String district,
                                         @RequestParam(defaultValue = "all") String filter,
                                         HttpServletRequest http) {
        requireCaller(http);
        List<CompanionDomain.PulseFeedItem> all = CompanionDomain.pulseFeed(stateCode, district);
        String normFilter = filter == null ? "all" : filter.trim().toLowerCase(Locale.ROOT);
        List<CompanionDomain.PulseFeedItem> items = switch (normFilter) {
            case "official" -> all.stream().filter(i -> i.score().totalPercent() >= 85).toList();
            case "social" -> all.stream().filter(i -> "social_rumour".equals(i.category())
                    || "regional_news".equals(i.category())).toList();
            default -> all;
        };
        return Map.of(
                "stateCode", CompanionDomain.normalizeState(stateCode),
                "filter", normFilter,
                "updatedAt", Instant.now().toString(),
                "items", items);
    }

    @PostMapping("/pulse/verify")
    @ResponseStatus(HttpStatus.CREATED)
    public TruthVerificationView verifyPulse(@Valid @RequestBody VerifyPulseRequest req, HttpServletRequest http) {
        Caller caller = requireCaller(http);
        String rawUrl = req.url() == null ? "" : req.url().trim();
        String rawText = req.text() == null ? "" : req.text().trim();
        if (rawUrl.isEmpty() && rawText.isEmpty()) {
            throw ApiException.badRequest("Provide a URL or forward text to verify");
        }

        CompanionDomain.UrlSafetyResult safety = null;
        if (!rawUrl.isEmpty()) {
            safety = CompanionDomain.validatePublicSocialUrl(rawUrl);
            if (!safety.ok()) {
                throw ApiException.badRequest(safety.reason());
            }
        }

        CompanionDomain.TruthScoreResult score = CompanionDomain.evaluateForwardTruth(safety, rawText);
        List<String> warnings = new ArrayList<>();
        if (safety != null) warnings.addAll(safety.warnings());
        if (score.scamWarning() != null) warnings.add(score.scamWarning());
        if (score.recycledWarning() != null) warnings.add(score.recycledWarning());

        String id = "TR-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String platform = safety != null ? safety.platform() : "whatsapp";
        boolean scamRisk = (safety != null && safety.scamRisk()) || score.scamWarning() != null;

        TruthVerification saved = truthRepo.save(new TruthVerification(
                id, writeFarmId(caller), caller.email(),
                safety == null ? null : safety.normalizedUrl(),
                rawText.isEmpty() ? null : rawText,
                platform, score.totalPercent(), score.tierLabel(),
                score.breakdown().officialGovt(), score.breakdown().crossSource(),
                score.breakdown().recency(), score.breakdown().groundSafety(),
                scamRisk, String.join("||", warnings), Instant.now()));
        return TruthVerificationView.of(saved);
    }

    @GetMapping("/pulse/history")
    public List<TruthVerificationView> pulseHistory(@RequestParam(required = false) String farmId, HttpServletRequest http) {
        requireCaller(http);
        String scope = CallerContext.scopeListFilter(http, farmId);
        List<TruthVerification> rows = scope == null
                ? truthRepo.findAllByOrderByVerifiedAtDesc()
                : truthRepo.findByFarmIdOrderByVerifiedAtDesc(scope);
        return rows.stream().map(TruthVerificationView::of).toList();
    }

    // ─── Mandi & MSP Break-Even ───────────────────────────────────────────────

    public record BreakEvenRequest(double inputCostPerAcre, double expectedYieldQuintals,
                                   double modalPriceInr, double transportPerQuintal) {}

    @GetMapping("/mandi")
    public Map<String, Object> mandi(@RequestParam(defaultValue = "OD") String stateCode,
                                     @RequestParam(required = false) String crop,
                                     HttpServletRequest http) {
        requireCaller(http);
        String normState = CompanionDomain.normalizeState(stateCode);
        return Map.of(
                "stateCode", normState,
                "crop", crop == null || crop.isBlank() ? "ALL" : crop.trim(),
                "rates", CompanionDomain.mandiRates(normState, crop));
    }

    @PostMapping("/mandi/break-even")
    public CompanionDomain.BreakEvenResult breakEven(@RequestBody BreakEvenRequest req, HttpServletRequest http) {
        requireCaller(http);
        return CompanionDomain.calculateBreakEven(
                req.inputCostPerAcre(), req.expectedYieldQuintals(),
                req.modalPriceInr(), req.transportPerQuintal());
    }

    // ─── Govt Schemes & PMKSY ─────────────────────────────────────────────────

    public record PmksyRequest(double landAcres, String farmerCategory, String stateCode) {}

    @GetMapping("/schemes")
    public Map<String, Object> schemes(@RequestParam(defaultValue = "OD") String stateCode, HttpServletRequest http) {
        requireCaller(http);
        String normState = CompanionDomain.normalizeState(stateCode);
        return Map.of(
                "stateCode", normState,
                "schemes", CompanionDomain.schemesCatalog(normState));
    }

    @PostMapping("/schemes/pmksy-estimate")
    public CompanionDomain.PmksyEstimate pmksyEstimate(@RequestBody PmksyRequest req, HttpServletRequest http) {
        requireCaller(http);
        return CompanionDomain.estimatePmksySubsidy(req.landAcres(), req.farmerCategory(), req.stateCode());
    }

    // ─── Farmer Preferences ───────────────────────────────────────────────────

    public record PreferencesRequest(
            @Size(max = 16) String farmerMode,
            @Size(max = 12) String languageCode,
            @Size(max = 12) String language,
            @Size(max = 10) String stateCode,
            @Size(max = 80) String districtName,
            @Size(max = 80) String mandalOrBlock,
            Double latitude,
            Double longitude,
            Double lat,
            Double lon,
            Double inputCostPerAcre,
            Double expectedYieldQuintals,
            Double transportPerQuintal,
            @Size(max = 2000) String agristackChecklistJson) {}

    public record PreferencesView(
            String farmId, String farmScope, String ownerEmail, String farmerMode,
            String languageCode, String language,
            String stateCode, String districtName, String mandalOrBlock,
            Double latitude, Double longitude, Double lat, Double lon,
            Double inputCostPerAcre, Double expectedYieldQuintals, Double transportPerQuintal,
            String agristackChecklistJson, Instant updatedAt) {
        static PreferencesView of(FarmerPreference p) {
            return new PreferencesView(p.getFarmId(), p.getFarmId(), p.getOwnerEmail(), p.getFarmerMode(),
                    p.getLanguageCode(), p.getLanguageCode(), p.getStateCode(), p.getDistrictName(),
                    p.getMandalOrBlock(), p.getLatitude(), p.getLongitude(), p.getLatitude(), p.getLongitude(),
                    p.getInputCostPerAcre(), p.getExpectedYieldQuintals(), p.getTransportPerQuintal(),
                    p.getAgristackChecklistJson(), p.getUpdatedAt());
        }
    }

    @GetMapping("/preferences")
    public PreferencesView getPreferences(@RequestParam(required = false) String farmId, HttpServletRequest http) {
        Caller caller = requireCaller(http);
        String targetFarm = caller.privileged() && farmId != null && !farmId.isBlank()
                ? farmId.trim()
                : writeFarmId(caller);
        CallerContext.requireAccess(http, targetFarm, "Farmer preferences", targetFarm);
        FarmerPreference pref = prefRepo.findById(targetFarm)
                .orElseGet(() -> new FarmerPreference(targetFarm, caller.email()));
        return PreferencesView.of(pref);
    }

    @PutMapping("/preferences")
    public PreferencesView savePreferences(@Valid @RequestBody PreferencesRequest req, HttpServletRequest http) {
        Caller caller = requireCaller(http);
        String targetFarm = writeFarmId(caller);
        FarmerPreference pref = prefRepo.findById(targetFarm)
                .orElseGet(() -> new FarmerPreference(targetFarm, caller.email()));
        String lang = firstNonBlank(req.languageCode(), req.language());
        Double resolvedLat = req.latitude() != null ? req.latitude() : req.lat();
        Double resolvedLon = req.longitude() != null ? req.longitude() : req.lon();
        pref.update(caller.email(), req.farmerMode(), lang, req.stateCode(),
                req.districtName(), req.mandalOrBlock(), resolvedLat, resolvedLon,
                req.inputCostPerAcre(), req.expectedYieldQuintals(), req.transportPerQuintal(),
                req.agristackChecklistJson());
        return PreferencesView.of(prefRepo.save(pref));
    }

    // ─── FPO Multi-Parcel Summary (Eureka East-West Discovery) ─────────────────

    @GetMapping("/fpo/summary")
    public Map<String, Object> fpoSummary(@RequestParam(required = false) String farmId, HttpServletRequest http) {
        requireCaller(http);
        String scope = CallerContext.scopeListFilter(http, farmId);
        FpoDiscoveryClient.FpoPeerSummary peers = fpoClient.fetchPeerSummary(scope);

        long roznamchaCount = scope == null
                ? roznamchaRepo.count()
                : roznamchaRepo.findByFarmIdOrderByRecordedAtDesc(scope).size();
        long pmfbyCount = scope == null
                ? pmfbyRepo.count()
                : pmfbyRepo.findByFarmIdOrderByCreatedAtDesc(scope).size();
        List<String> degradedPeers = peers.peerStatus().entrySet().stream()
                .filter(e -> "OFFLINE".equals(e.getValue()))
                .map(Map.Entry::getKey)
                .toList();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("farmScope", scope == null ? "ALL" : scope);
        summary.put("cropCount", peers.crops().size());
        summary.put("totalCrops", peers.crops().size());
        summary.put("totalParcels", peers.crops().size());
        summary.put("sensorCount", peers.sensors().size());
        summary.put("totalSensors", peers.sensors().size());
        summary.put("valveCount", peers.valves().size());
        summary.put("totalValves", peers.valves().size());
        summary.put("roznamchaCount", roznamchaCount);
        summary.put("pmfbyPackCount", pmfbyCount);
        summary.put("degraded", peers.degraded());
        summary.put("degradedPeers", degradedPeers);
        summary.put("peerStatus", peers.peerStatus());
        summary.put("generatedAt", Instant.now().toString());
        summary.put("crops", peers.crops());
        summary.put("sensors", peers.sensors());
        summary.put("valves", peers.valves());
        return summary;
    }

    private static String firstNonBlank(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) return primary;
        if (fallback != null && !fallback.isBlank()) return fallback;
        return null;
    }
}

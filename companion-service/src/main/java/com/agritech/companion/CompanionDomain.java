package com.agritech.companion;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Pure, deterministic domain logic for the Daily Kisan Companion:
 * SSRF URL safety, 4-factor Truth Score, Mandi Break-Even, PMKSY 45%/55% subsidy,
 * PMFBY 72-hr deadline, SHA-256 Roznamcha signing, and curated regional catalogs.
 */
public final class CompanionDomain {

    private static final Duration PMFBY_WINDOW = Duration.ofHours(72);
    private static final double BASE_DRIP_COST_PER_ACRE_INR = 45_000.0;

    private static final Set<String> URL_SHORTENERS = Set.of(
            "bit.ly", "tinyurl.com", "t.co", "goo.gl", "rb.gy",
            "cutt.ly", "is.gd", "ow.ly", "shorturl.at"
    );

    private static final List<Pattern> LOOKALIKE_PHISHING_PATTERNS = List.of(
            Pattern.compile("pm-?kisan-", Pattern.CASE_INSENSITIVE),
            Pattern.compile("pmkisan[^.]*\\.(com|in|org|net|xyz|top|online|site|click|info)$", Pattern.CASE_INSENSITIVE),
            Pattern.compile("kisan-?registration", Pattern.CASE_INSENSITIVE),
            Pattern.compile("pmfby-", Pattern.CASE_INSENSITIVE),
            Pattern.compile("kisan-?(yojana|bonus|subsidy|fund|grant)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("sarkari-?(kisan|yojana)", Pattern.CASE_INSENSITIVE),
            Pattern.compile("free-?(tractor|fertilizer|urea|solar-?pump)", Pattern.CASE_INSENSITIVE)
    );

    private static final Pattern APK_IN_PATH = Pattern.compile("\\.apk($|[?&#/])", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMERIC_OR_HEX_HOST = Pattern.compile("^(\\d+|0x[0-9a-f]+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern DOTTED_IPV4 = Pattern.compile("^\\d{1,3}(\\.\\d{1,3}){3}$");
    private static final Pattern SCAM_TEXT_PATTERN = Pattern.compile(
            "(\\.apk\\b|registration\\s*fee|processing\\s*fee|share\\s*(your\\s*)?(otp|pin)|click\\s*to\\s*claim\\s*(pm-?kisan|bonus))",
            Pattern.CASE_INSENSITIVE
    );

    private static final Map<String, int[]> STATE_PMKSY_TOPUPS = Map.ofEntries(
            Map.entry("AP", new int[]{35, 25}),
            Map.entry("TS", new int[]{35, 25}),
            Map.entry("TN", new int[]{35, 30}),
            Map.entry("KA", new int[]{35, 25}),
            Map.entry("GJ", new int[]{25, 20}),
            Map.entry("MH", new int[]{25, 20}),
            Map.entry("HR", new int[]{25, 15}),
            Map.entry("OD", new int[]{20, 15}),
            Map.entry("RJ", new int[]{20, 15}),
            Map.entry("BR", new int[]{20, 15}),
            Map.entry("KL", new int[]{20, 15}),
            Map.entry("MP", new int[]{15, 10}),
            Map.entry("UP", new int[]{15, 10}),
            Map.entry("WB", new int[]{15, 10}),
            Map.entry("PB", new int[]{0, 0})
    );

    private static final Map<String, String> STATE_NAMES = Map.ofEntries(
            Map.entry("OD", "Odisha"),
            Map.entry("AP", "Andhra Pradesh"),
            Map.entry("PB", "Punjab"),
            Map.entry("MH", "Maharashtra"),
            Map.entry("UP", "Uttar Pradesh"),
            Map.entry("MP", "Madhya Pradesh"),
            Map.entry("TN", "Tamil Nadu"),
            Map.entry("KA", "Karnataka"),
            Map.entry("GJ", "Gujarat"),
            Map.entry("WB", "West Bengal"),
            Map.entry("KL", "Kerala"),
            Map.entry("RJ", "Rajasthan"),
            Map.entry("HR", "Haryana"),
            Map.entry("BR", "Bihar"),
            Map.entry("TS", "Telangana")
    );

    private static final Map<String, String> DEFAULT_DISTRICTS = Map.ofEntries(
            Map.entry("OD", "Cuttack"),
            Map.entry("AP", "Guntur"),
            Map.entry("PB", "Ludhiana"),
            Map.entry("MH", "Nashik"),
            Map.entry("UP", "Lucknow"),
            Map.entry("MP", "Indore"),
            Map.entry("TN", "Thanjavur"),
            Map.entry("KA", "Belagavi"),
            Map.entry("GJ", "Rajkot"),
            Map.entry("WB", "Bardhaman"),
            Map.entry("KL", "Palakkad"),
            Map.entry("RJ", "Kota"),
            Map.entry("HR", "Karnal"),
            Map.entry("BR", "Patna"),
            Map.entry("TS", "Warangal")
    );

    private static final Map<String, Double> STATE_PRICE_MODIFIERS = Map.ofEntries(
            Map.entry("OD", 0.98), Map.entry("AP", 1.03), Map.entry("PB", 1.02),
            Map.entry("MH", 1.04), Map.entry("UP", 0.99), Map.entry("MP", 0.97),
            Map.entry("TN", 1.05), Map.entry("KA", 1.02), Map.entry("GJ", 1.03),
            Map.entry("WB", 1.01), Map.entry("KL", 1.08), Map.entry("RJ", 1.00),
            Map.entry("HR", 1.02), Map.entry("BR", 0.97), Map.entry("TS", 1.02)
    );

    public record CropBand(String crop, String season, String variety, int modal, int spread, Integer mspInr, int arrivals) {}

    private static final List<CropBand> CROP_BANDS = List.of(
            new CropBand("Paddy", "Kharif", "Swarna / Common", 2420, 140, 2369, 64),
            new CropBand("Wheat", "Rabi", "HD-2967 / Sharbati", 2560, 130, 2425, 82),
            new CropBand("Maize", "Kharif", "Hybrid Yellow", 2340, 150, 2400, 38),
            new CropBand("Mustard", "Rabi", "Black Sarson", 6180, 260, 5950, 29),
            new CropBand("Cotton", "Kharif", "MCU-5 / Shankar-6", 7940, 340, 7710, 44),
            new CropBand("Groundnut", "Kharif", "G-20 Bold", 7180, 320, 7263, 25),
            new CropBand("Soybean", "Kharif", "JS-335 Yellow", 5190, 240, 5328, 51),
            new CropBand("Tur/Arhar", "Kharif", "Red Whole FAQ", 8280, 380, 8000, 19),
            new CropBand("Onion", "Horticulture", "Nasik Red", 2150, 420, null, 96),
            new CropBand("Tomato", "Horticulture", "Desi / Hybrid", 1840, 360, null, 58),
            new CropBand("Potato", "Horticulture", "Jyoti / Kufri", 1620, 240, null, 110)
    );

    public record UrlSafetyResult(boolean ok, String reason, String normalizedUrl, String platform,
                                  List<String> warnings, boolean scamRisk) {}

    public record TruthScoreBreakdown(int officialGovt, int crossSource, int recency, int groundSafety) {}

    public record TruthScoreResult(int totalPercent, String tierLabel, TruthScoreBreakdown breakdown,
                                   String scamWarning, String recycledWarning) {}

    public record BreakEvenResult(long breakEvenPerQuintal, long netModalPerQuintal, long profitPerQuintal,
                                  double marginPercent, String verdict) {}

    public record PmksyEstimate(long baseSystemCostInr, int subsidyPercent, int centralSharePercent,
                                int stateTopUpPercent, long subsidyAmountInr, long netFarmerCostInr) {}

    public record PmfbyDeadlineStatus(String deadlineIso, long remainingMs, double remainingHours,
                                      boolean expired, boolean urgent) {}

    public record MandiRateRow(String id, String stateCode, String districtName, String mandiName,
                               String source, String crop, String variety, int minPriceInr,
                               int modalPriceInr, int maxPriceInr, Integer mspInr,
                               Integer mspDeltaInr, int arrivalTonnes, int distanceKm, String updatedAt) {}

    public record AgriSchemeEntry(String id, String name, String scope, String stateCode, String category,
                                  String benefitSummary, String eligibility, String helpline, String officialUrl) {}

    public record PulseCitation(String title, String url) {}

    public record PulseFeedItem(String id, String category, String title, String summary, String sourceName,
                                String platform, String publishedLabel, String locationLabel,
                                TruthScoreResult score, List<PulseCitation> citations) {}

    private CompanionDomain() {}

    /**
     * Validates that a submitted social/news URL is a safe public HTTP(S) target (no SSRF),
     * classifies its platform, and flags APK downloads, URL shorteners, or lookalike phishing hosts.
     */
    public static UrlSafetyResult validatePublicSocialUrl(String rawUrl) {
        String trimmed = rawUrl == null ? "" : rawUrl.trim();
        if (trimmed.isEmpty()) {
            return new UrlSafetyResult(false, "Please enter a valid http:// or https:// URL.", null, null, List.of(), false);
        }

        URI parsed;
        try {
            parsed = URI.create(trimmed);
        } catch (IllegalArgumentException e) {
            return new UrlSafetyResult(false, "Invalid URL format. Include https:// before the domain.", null, null, List.of(), false);
        }

        String scheme = parsed.getScheme() == null ? "" : parsed.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            return new UrlSafetyResult(false, "Unsupported URL scheme \"" + scheme + "\". Only http and https are allowed.",
                    null, null, List.of(), false);
        }

        if (parsed.getUserInfo() != null && !parsed.getUserInfo().isEmpty()) {
            return new UrlSafetyResult(false, "URLs with embedded credentials are not permitted.", null, null, List.of(), false);
        }

        String rawHost = parsed.getHost();
        if (rawHost == null || rawHost.isBlank()) {
            return new UrlSafetyResult(false, "Invalid URL host.", null, null, List.of(), false);
        }

        String hostname = rawHost.replaceAll("^\\[|\\]$", "").replaceAll("\\.+$", "").toLowerCase(Locale.ROOT);
        if (isBlockedHost(hostname)) {
            return new UrlSafetyResult(false, "Private, loopback, or internal network addresses cannot be verified.",
                    null, null, List.of(), false);
        }

        String platform = classifyPlatform(hostname);
        List<String> warnings = new ArrayList<>();
        boolean scamRisk = false;

        String path = parsed.getRawPath() == null ? "" : parsed.getRawPath();
        String query = parsed.getRawQuery() == null ? "" : "?" + parsed.getRawQuery();
        String pathAndQuery = (path + query).toLowerCase(Locale.ROOT);

        if (APK_IN_PATH.matcher(pathAndQuery).find()) {
            scamRisk = true;
            warnings.add("Direct .apk file download detected - high malware/banking-fraud risk.");
        }
        if (URL_SHORTENERS.contains(hostname)) {
            scamRisk = true;
            warnings.add("Shortened link (" + hostname + ") hides the true destination domain.");
        }
        if (!"gov".equals(platform) && LOOKALIKE_PHISHING_PATTERNS.stream().anyMatch(p -> p.matcher(hostname).find())) {
            scamRisk = true;
            warnings.add("Lookalike domain \"" + hostname + "\" is not an official .gov.in or .nic.in portal.");
        }

        return new UrlSafetyResult(true, null, parsed.toString(), platform, List.copyOf(warnings), scamRisk);
    }

    /** Deterministic 4-factor Truth Score (0..100%) -> VERIFIED_OFFICIAL | PARTIALLY_VERIFIED | UNVERIFIED_RUMOUR. */
    public static TruthScoreResult computeTruthScore(int officialGovt, int crossSource, int recency,
                                                     int groundSafety, boolean scamSignal) {
        int govt = clamp(officialGovt, 50);
        int cross = clamp(crossSource, 20);
        int rec = clamp(recency, 15);
        int safety = scamSignal ? 0 : clamp(groundSafety, 15);

        int total = clamp(govt + cross + rec + safety, 100);
        String tier = total >= 85 ? "VERIFIED_OFFICIAL"
                : total >= 55 ? "PARTIALLY_VERIFIED"
                : "UNVERIFIED_RUMOUR";

        String scamWarning = scamSignal
                ? "Scam risk detected (suspicious link, APK download, or unverified fee/OTP demand). Do not tap install or share Aadhaar/bank details."
                : null;
        String recycledWarning = rec == 0
                ? "Old or undated forward - may be recycled from a previous season."
                : null;

        return new TruthScoreResult(total, tier, new TruthScoreBreakdown(govt, cross, rec, safety), scamWarning, recycledWarning);
    }

    /** Evaluates submitted URL + optional forward text deterministically with SSRF protection. */
    public static TruthScoreResult evaluateForwardTruth(UrlSafetyResult urlSafety, String text) {
        String combinedText = text == null ? "" : text;
        boolean textScam = SCAM_TEXT_PATTERN.matcher(combinedText).find();
        boolean scamSignal = (urlSafety != null && urlSafety.scamRisk()) || textScam;
        String platform = urlSafety == null ? "whatsapp" : urlSafety.platform();

        int officialGovt = "gov".equals(platform) ? 50 : "youtube".equals(platform) || "x".equals(platform) ? 20 : 10;
        int crossSource = "gov".equals(platform) ? 20 : scamSignal ? 4 : 12;
        int recency = combinedText.toLowerCase(Locale.ROOT).contains("2019")
                || combinedText.toLowerCase(Locale.ROOT).contains("2020") ? 0 : 15;
        int groundSafety = scamSignal ? 0 : ("gov".equals(platform) ? 15 : 12);

        return computeTruthScore(officialGovt, crossSource, recency, groundSafety, scamSignal);
    }

    /** Calculates per-quintal mandi break-even profit and SELL_NOW | HOLD | WATCH verdict. Safe when yield <= 0. */
    public static BreakEvenResult calculateBreakEven(double inputCostPerAcre, double expectedYieldQuintals,
                                                     double modalPriceInr, double transportPerQuintal) {
        double safeCost = Math.max(0.0, finiteOrZero(inputCostPerAcre));
        double safeYield = finiteOrZero(expectedYieldQuintals);
        double safeModal = Math.max(0.0, finiteOrZero(modalPriceInr));
        double safeTransport = Math.max(0.0, finiteOrZero(transportPerQuintal));
        long netModal = Math.round(Math.max(0.0, safeModal - safeTransport));

        if (safeYield <= 0.0) {
            return new BreakEvenResult(0L, netModal, 0L, 0.0, "HOLD");
        }

        long breakEven = Math.round(safeCost / safeYield);
        long profit = netModal - breakEven;
        double marginPercent;
        if (breakEven > 0) {
            marginPercent = Math.round((profit / (double) breakEven) * 1000.0) / 10.0;
        } else {
            marginPercent = netModal > 0 ? 100.0 : 0.0;
        }

        long healthyThreshold = Math.max(100L, Math.round(breakEven * 0.1));
        String verdict = profit >= healthyThreshold ? "SELL_NOW"
                : profit >= 0 ? "WATCH"
                : "HOLD";

        return new BreakEvenResult(breakEven, netModal, profit, marginPercent, verdict);
    }

    /** PMKSY Per Drop More Crop estimator: 55% central share for small/marginal, 45% for others + state top-up. */
    public static PmksyEstimate estimatePmksySubsidy(double landAcres, String farmerCategory, String stateCode) {
        double safeAcres = Double.isFinite(landAcres) && landAcres > 0 ? landAcres : 0.0;
        boolean smallMarginal = farmerCategory != null && (
                farmerCategory.trim().equalsIgnoreCase("small_marginal")
                        || farmerCategory.trim().equalsIgnoreCase("small")
                        || farmerCategory.trim().equalsIgnoreCase("marginal"));
        int centralShare = smallMarginal ? 55 : 45;
        String normState = normalizeState(stateCode);
        int[] topUps = STATE_PMKSY_TOPUPS.get(normState);
        int rawTopUp = topUps == null ? 0 : (smallMarginal ? topUps[0] : topUps[1]);
        int stateTopUp = Math.max(0, Math.min(rawTopUp, 90 - centralShare));
        int totalPct = centralShare + stateTopUp;

        long baseCost = Math.round(safeAcres * BASE_DRIP_COST_PER_ACRE_INR);
        long subsidy = Math.round((baseCost * totalPct) / 100.0);
        long netCost = Math.max(0L, baseCost - subsidy);

        return new PmksyEstimate(baseCost, totalPct, centralShare, stateTopUp, subsidy, netCost);
    }

    /** Computes 72-hour PMFBY localized calamity reporting countdown status. */
    public static PmfbyDeadlineStatus computePmfbyDeadline(Instant incidentAt, Instant now) {
        Instant safeNow = now == null ? Instant.now() : now;
        Instant safeIncident = incidentAt == null ? safeNow : incidentAt;
        Instant deadline = safeIncident.plus(PMFBY_WINDOW);
        long remainingMs = Math.max(0L, Duration.between(safeNow, deadline).toMillis());
        double remainingHours = Math.round((remainingMs / 3_600_000.0) * 10.0) / 10.0;
        boolean expired = !safeNow.isBefore(deadline);
        boolean urgent = !expired && remainingMs < Duration.ofHours(24).toMillis();
        return new PmfbyDeadlineStatus(deadline.toString(), remainingMs, remainingHours, expired, urgent);
    }

    /** SHA-256 tamper-evident signature (`SIG-...`) for Roznamcha daily log entries. */
    public static String signRoznamcha(String farmId, String eventType, String summary, Instant recordedAt) {
        String canonical = String.join("|",
                farmId == null ? "" : farmId.trim(),
                eventType == null ? "" : eventType.trim().toLowerCase(Locale.ROOT),
                summary == null ? "" : summary.trim(),
                recordedAt == null ? "" : recordedAt.toString());
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(canonical.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder("SIG-");
            for (int i = 0; i < 8; i++) {
                hex.append(String.format("%02X", digest[i]));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /** Curated state & crop mandi modal rates + 2025-26 MSP benchmarks. */
    public static List<MandiRateRow> mandiRates(String stateCode, String crop) {
        String state = normalizeState(stateCode);
        String district = DEFAULT_DISTRICTS.getOrDefault(state, "Cuttack");
        double modifier = STATE_PRICE_MODIFIERS.getOrDefault(state, 1.0);
        String filterCrop = crop == null ? "" : crop.trim();
        String updatedAt = LocalDate.now(ZoneOffset.UTC) + "T06:00:00Z";

        List<CropBand> selected = CROP_BANDS.stream()
                .filter(b -> filterCrop.isEmpty() || "ALL".equalsIgnoreCase(filterCrop)
                        || b.crop().equalsIgnoreCase(filterCrop))
                .toList();
        if (selected.isEmpty()) selected = CROP_BANDS;

        List<MandiRateRow> rows = new ArrayList<>();
        for (int i = 0; i < selected.size(); i++) {
            CropBand band = selected.get(i);
            int jitter = deterministicOffset(state + "-" + district + "-" + band.crop());
            int modal = Math.max(400, (int) (Math.round((band.modal() * modifier + jitter) / 5.0) * 5));
            int min = Math.max(300, modal - band.spread());
            int max = modal + (int) Math.round(band.spread() * 0.95);
            boolean enam = i % 2 == 0;
            Integer mspDelta = band.mspInr() == null ? null : modal - band.mspInr();
            rows.add(new MandiRateRow(
                    state + "-" + district.replace(' ', '-') + "-" + band.crop().replaceAll("[^a-zA-Z0-9]", ""),
                    state,
                    district,
                    district + (enam ? " e-NAM Mandi Yard" : " APMC Krishi Yard"),
                    enam ? "e-NAM" : "AGMARKNET APMC",
                    band.crop(),
                    band.variety(),
                    min,
                    modal,
                    max,
                    band.mspInr(),
                    mspDelta,
                    Math.max(8, band.arrivals() + ((i * 7) % 25) - 10),
                    6 + (i % 4) * 4,
                    updatedAt
            ));
        }
        return List.copyOf(rows);
    }

    /** Curated Central + State agricultural schemes catalog for a given state code. */
    public static List<AgriSchemeEntry> schemesCatalog(String stateCode) {
        String state = normalizeState(stateCode);
        String stateName = STATE_NAMES.getOrDefault(state, state);
        List<AgriSchemeEntry> entries = new ArrayList<>();
        entries.add(new AgriSchemeEntry("pm-kisan", "PM-KISAN Samman Nidhi", "central", null,
                "income_insurance", "Rs 6,000/year in three Rs 2,000 DBT instalments for cultivable landholders.",
                "Landholding farmer families with completed Aadhaar e-KYC & DBT bank seeding.",
                "155261 / 1800-11-5526", "https://pmkisan.gov.in"));
        entries.add(new AgriSchemeEntry("pmfby", "Pradhan Mantri Fasal Bima Yojana (PMFBY)", "central", null,
                "income_insurance", "Crop loss cover (2% Kharif, 1.5% Rabi, 5% commercial); 72-hr localized loss window.",
                "Loanee & non-loanee farmers including sharecroppers and tenant cultivators.",
                "14447", "https://pmfby.gov.in"));
        entries.add(new AgriSchemeEntry("pmksy", "PMKSY - Per Drop More Crop (Micro-Irrigation)", "central", null,
                "water_soil", "55% central subsidy for small/marginal farmers and 45% for other farmers on drip/sprinkler.",
                "Farmers installing approved drip or sprinkler sets on registered parcels.",
                "1800-180-1551", "https://pmksy.gov.in"));
        entries.add(new AgriSchemeEntry("agristack", "AgriStack 11-Digit Digital Farmer Registry", "central", null,
                "agristack_credit", "Single verified digital Farmer ID for paperless KCC, MSP procurement, and PM-KISAN.",
                "All cultivators with Aadhaar and state land/crop registry verification.",
                "1800-180-1551", "https://agristack.gov.in"));
        entries.add(new AgriSchemeEntry("kcc", "Kisan Credit Card (KCC) & Modified Interest Subvention", "central", null,
                "agristack_credit", "Short-term crop loans up to Rs 3 lakh at effective 4% p.a. on timely repayment.",
                "Farmers, tenant cultivators, and FPO members with AgriStack / land records.",
                "1800-180-1551", "https://www.myscheme.gov.in"));

        switch (state) {
            case "OD" -> {
                entries.add(new AgriSchemeEntry("od-cm-kisan", "CM-KISAN (Odisha) / KALIA Assistance", "state", "OD",
                        "income_insurance", "Rs 4,000/year in two instalments plus Krushak Samridhi paddy bonus.",
                        "Small, marginal, and landless agricultural households in Odisha.",
                        "1800-345-7100", "https://cmkisan.odisha.gov.in"));
                entries.add(new AgriSchemeEntry("od-go-sugam", "Odisha GO-SUGAM Micro-Irrigation", "state", "OD",
                        "water_soil", "Up to 75% combined drip/sprinkler support with 20% state top-up over PMKSY.",
                        "Odisha farmers registered on Krushak Odisha portal.",
                        "155333", "https://sugam.odisha.gov.in"));
            }
            case "AP" -> entries.add(new AgriSchemeEntry("ap-annadata", "Annadata Sukhibhava & APMIP Top-Up", "state", "AP",
                    "income_insurance", "State investment support + up to 90% micro-irrigation subsidy via Rythu Seva Kendra.",
                    "Andhra Pradesh landowners & CCRC tenant cultivators with e-Panta crop booking.",
                    "155251", "https://karshak.ap.gov.in"));
            case "PB" -> entries.add(new AgriSchemeEntry("pb-dsr", "Punjab Direct Seeding of Rice (DSR) Incentive", "state", "PB",
                    "water_soil", "Rs 1,500/acre water-saving incentive for DSR paddy and CRM machinery subsidy.",
                    "Punjab farmers verified on Anaaj Kharid & AgriMachineryPB portals.",
                    "1800-180-1551", "https://agri.punjab.gov.in"));
            case "MH" -> entries.add(new AgriSchemeEntry("mh-namo-shetkari", "Namo Shetkari Mahasanman Nidhi", "state", "MH",
                    "income_insurance", "Additional Rs 6,000/year state DBT over PM-KISAN (total Rs 12,000/year).",
                    "PM-KISAN eligible farmers in Maharashtra via MahaDBT.",
                    "1800-120-8040", "https://mahadbt.maharashtra.gov.in"));
            default -> entries.add(new AgriSchemeEntry(state.toLowerCase(Locale.ROOT) + "-state-agri",
                    stateName + " State Horticulture & PMKSY Top-Up", "state", state,
                    "water_soil", "State DBT top-up over central PMKSY micro-irrigation and seed-kit subsidies.",
                    "Registered cultivators in " + stateName + " with AgriStack Farmer ID.",
                    "1800-180-1551", "https://agricoop.gov.in"));
        }
        return List.copyOf(entries);
    }

    /** Curated State Agri-Pulse feed items for a state and district. */
    public static List<PulseFeedItem> pulseFeed(String stateCode, String district) {
        String state = normalizeState(stateCode);
        String stateName = STATE_NAMES.getOrDefault(state, state);
        String dist = (district == null || district.isBlank())
                ? DEFAULT_DISTRICTS.getOrDefault(state, "Statewide")
                : district.trim();
        String locationLabel = dist + ", " + stateName;

        return List.of(
                new PulseFeedItem(
                        "pulse-" + state + "-official-state",
                        "official_scheme",
                        stateName + " Agriculture DBT & PM-KISAN e-KYC Window",
                        "Official " + stateName + " input support and PM-KISAN e-KYC verification are active on .gov.in portals without agent fees.",
                        stateName + " Dept. of Agriculture",
                        "gov",
                        "Today 06:00 AM",
                        locationLabel,
                        computeTruthScore(50, 20, 15, 15, false),
                        List.of(new PulseCitation("PM-KISAN Official Portal", "https://pmkisan.gov.in/"))
                ),
                new PulseFeedItem(
                        "pulse-" + state + "-imd-weather",
                        "weather_alert",
                        "IMD Agromet Spray & Irrigation Bulletin - " + dist,
                        "IMD Agromet guidance for " + locationLabel + " recommends foliar sprays during low-wind morning hours (<15 km/h).",
                        "IMD Agromet Division (mausam.imd.gov.in)",
                        "gov",
                        "2h ago",
                        locationLabel,
                        computeTruthScore(48, 18, 15, 15, false),
                        List.of(new PulseCitation("IMD Agromet Advisories", "https://mausam.imd.gov.in/"))
                ),
                new PulseFeedItem(
                        "pulse-" + state + "-pmfby-72h",
                        "official_scheme",
                        "PMFBY 72-Hour Localized Calamity Reporting Reminder",
                        "Farmers facing hailstorm, landslide, or inundation damage must log geo-tagged intimation within 72 hours on pmfby.gov.in.",
                        "PMFBY Official Portal (pmfby.gov.in)",
                        "gov",
                        "Today 07:15 AM",
                        locationLabel,
                        computeTruthScore(50, 20, 15, 12, false),
                        List.of(new PulseCitation("PMFBY Official Guidelines", "https://pmfby.gov.in/"))
                ),
                new PulseFeedItem(
                        "pulse-" + state + "-rumour-apk",
                        "social_rumour",
                        "Fact-Check: Fake PM-KISAN Bonus App.apk & Rs 499 Registration Forward",
                        "WhatsApp forwards in " + dist + " promising instant PM-KISAN bonus via .apk files or fees are fraudulent.",
                        "WhatsApp Rumour Shield / PIB Fact Check",
                        "whatsapp",
                        "1h ago",
                        locationLabel,
                        computeTruthScore(0, 10, 15, 0, true),
                        List.of(new PulseCitation("PIB Fact Check", "https://pib.gov.in/"))
                )
        );
    }

    public static String normalizeState(String stateCode) {
        if (stateCode == null || stateCode.isBlank()) return "OD";
        String upper = stateCode.trim().toUpperCase(Locale.ROOT);
        return STATE_NAMES.containsKey(upper) ? upper : upper;
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(max, value));
    }

    private static double finiteOrZero(double v) {
        return Double.isFinite(v) ? v : 0.0;
    }

    private static int deterministicOffset(String seed) {
        int hash = 0;
        for (int i = 0; i < seed.length(); i++) {
            hash = (hash * 31 + seed.charAt(i)) % 997;
        }
        return ((hash % 11) - 5) * 15;
    }

    private static String classifyPlatform(String host) {
        if (hostMatches(host, "whatsapp.com") || hostMatches(host, "wa.me")) return "whatsapp";
        if (hostMatches(host, "instagram.com") || hostMatches(host, "instagr.am")) return "instagram";
        if (hostMatches(host, "reddit.com") || hostMatches(host, "redd.it")) return "reddit";
        if (hostMatches(host, "x.com") || hostMatches(host, "twitter.com")) return "x";
        if (hostMatches(host, "youtube.com") || hostMatches(host, "youtu.be")) return "youtube";
        if (hostMatches(host, "gov.in") || hostMatches(host, "nic.in")) return "gov";
        return "web";
    }

    private static boolean hostMatches(String hostname, String domain) {
        return hostname.equals(domain) || hostname.endsWith("." + domain);
    }

    private static boolean isBlockedHost(String host) {
        if (host == null || host.isBlank()) return true;
        if ("localhost".equals(host) || host.endsWith(".localhost")
                || host.endsWith(".local") || host.endsWith(".internal")
                || "0.0.0.0".equals(host)) {
            return true;
        }
        if (NUMERIC_OR_HEX_HOST.matcher(host).matches()) return true;

        if (DOTTED_IPV4.matcher(host).matches()) {
            int[] octets = parseIpv4(host);
            return octets == null || isPrivateOrReservedIpv4(octets[0], octets[1], octets[2], octets[3]);
        }

        if (host.contains(":")) {
            return isBlockedIpv6Literal(host);
        }
        return false;
    }

    private static int[] parseIpv4(String host) {
        String[] parts = host.split("\\.");
        if (parts.length != 4) return null;
        int[] nums = new int[4];
        for (int i = 0; i < 4; i++) {
            try {
                int v = Integer.parseInt(parts[i]);
                if (v < 0 || v > 255) return null;
                nums[i] = v;
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return nums;
    }

    private static boolean isPrivateOrReservedIpv4(int a, int b, int c, int d) {
        if (a == 0 || a == 10 || a == 127) return true;
        if (a == 169 && b == 254) return true;
        if (a == 172 && b >= 16 && b <= 31) return true;
        if (a == 192 && b == 168) return true;
        if (a == 100 && b >= 64 && b <= 127) return true;
        return a >= 224;
    }

    private static boolean isBlockedIpv6Literal(String host) {
        try {
            // Safe only because caller ensured host contains ':' (an IPv6 literal, no DNS lookup).
            InetAddress addr = InetAddress.getByName("[" + host + "]");
            if (addr instanceof Inet4Address v4) {
                byte[] b = v4.getAddress();
                return isPrivateOrReservedIpv4(b[0] & 0xff, b[1] & 0xff, b[2] & 0xff, b[3] & 0xff);
            }
            if (addr instanceof Inet6Address v6) {
                if (v6.isAnyLocalAddress() || v6.isLoopbackAddress() || v6.isLinkLocalAddress()
                        || v6.isSiteLocalAddress() || v6.isMulticastAddress()) {
                    return true;
                }
                byte[] b = v6.getAddress();
                int firstByte = b[0] & 0xff;
                // fc00::/7 Unique Local Addresses
                return (firstByte & 0xfe) == 0xfc;
            }
            return true;
        } catch (Exception e) {
            return true;
        }
    }
}

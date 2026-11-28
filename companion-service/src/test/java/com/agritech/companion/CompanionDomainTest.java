package com.agritech.companion;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.*;

class CompanionDomainTest {

    @Test
    void validatePublicSocialUrlBlocksSsrfAndClassifiesPlatforms() {
        assertFalse(CompanionDomain.validatePublicSocialUrl("file:///etc/passwd").ok());
        assertFalse(CompanionDomain.validatePublicSocialUrl("http://localhost:8080/api").ok());
        assertFalse(CompanionDomain.validatePublicSocialUrl("http://127.0.0.1/admin").ok());
        assertFalse(CompanionDomain.validatePublicSocialUrl("http://10.0.0.5/internal").ok());
        assertFalse(CompanionDomain.validatePublicSocialUrl("http://172.16.0.1/metrics").ok());
        assertFalse(CompanionDomain.validatePublicSocialUrl("http://192.168.1.1").ok());
        assertFalse(CompanionDomain.validatePublicSocialUrl("http://169.254.169.254/latest/meta-data").ok());
        assertFalse(CompanionDomain.validatePublicSocialUrl("http://[::1]:8080/").ok());
        assertFalse(CompanionDomain.validatePublicSocialUrl("http://[fc00::1]/").ok());
        assertFalse(CompanionDomain.validatePublicSocialUrl("https://user:pass@pmkisan.gov.in/").ok());

        var gov = CompanionDomain.validatePublicSocialUrl("https://pmkisan.gov.in/");
        assertTrue(gov.ok());
        assertEquals("gov", gov.platform());
        assertFalse(gov.scamRisk());

        var apk = CompanionDomain.validatePublicSocialUrl("https://example.com/pm-kisan-bonus.apk");
        assertTrue(apk.ok());
        assertTrue(apk.scamRisk());

        var shortener = CompanionDomain.validatePublicSocialUrl("https://bit.ly/free-kisan");
        assertTrue(shortener.ok());
        assertEquals("web", shortener.platform());
        assertTrue(shortener.scamRisk());

        var yt = CompanionDomain.validatePublicSocialUrl("https://youtu.be/abc123");
        assertTrue(yt.ok());
        assertEquals("youtube", yt.platform());
        assertFalse(yt.scamRisk());
    }

    @Test
    void computeTruthScoreEnforcesFourFactorsAndScamClamp() {
        var verified = CompanionDomain.computeTruthScore(50, 20, 15, 15, false);
        assertEquals(100, verified.totalPercent());
        assertEquals("VERIFIED_OFFICIAL", verified.tierLabel());
        assertNull(verified.scamWarning());

        var partial = CompanionDomain.computeTruthScore(25, 16, 15, 10, false);
        assertEquals(66, partial.totalPercent());
        assertEquals("PARTIALLY_VERIFIED", partial.tierLabel());

        var scam = CompanionDomain.computeTruthScore(50, 20, 15, 15, true);
        assertEquals(85, scam.totalPercent());
        assertEquals(0, scam.breakdown().groundSafety());
        assertNotNull(scam.scamWarning());

        var rumour = CompanionDomain.computeTruthScore(0, 5, 0, 15, true);
        assertEquals(5, rumour.totalPercent());
        assertEquals("UNVERIFIED_RUMOUR", rumour.tierLabel());
        assertNotNull(rumour.recycledWarning());
        assertNotNull(rumour.scamWarning());
    }

    @Test
    void calculateBreakEvenHandlesZeroYieldAndVerdicts() {
        var zeroYield = CompanionDomain.calculateBreakEven(25_000, 0, 2400, 100);
        assertEquals(0, zeroYield.breakEvenPerQuintal());
        assertEquals(0, zeroYield.profitPerQuintal());
        assertEquals("HOLD", zeroYield.verdict());

        var sellNow = CompanionDomain.calculateBreakEven(20_000, 20, 2500, 100);
        assertEquals(1000, sellNow.breakEvenPerQuintal());
        assertEquals(2400, sellNow.netModalPerQuintal());
        assertEquals(1400, sellNow.profitPerQuintal());
        assertEquals("SELL_NOW", sellNow.verdict());

        var hold = CompanionDomain.calculateBreakEven(40_000, 10, 2500, 100);
        assertEquals(4000, hold.breakEvenPerQuintal());
        assertEquals(-1600, hold.profitPerQuintal());
        assertEquals("HOLD", hold.verdict());
    }

    @Test
    void estimatePmksySubsidyApplies45And55SharesPlusStateTopUp() {
        var smallOd = CompanionDomain.estimatePmksySubsidy(2.0, "small_marginal", "OD");
        assertEquals(90_000L, smallOd.baseSystemCostInr());
        assertEquals(55, smallOd.centralSharePercent());
        assertEquals(20, smallOd.stateTopUpPercent());
        assertEquals(75, smallOd.subsidyPercent());
        assertEquals(67_500L, smallOd.subsidyAmountInr());
        assertEquals(22_500L, smallOd.netFarmerCostInr());

        var otherPb = CompanionDomain.estimatePmksySubsidy(2.0, "other", "PB");
        assertEquals(45, otherPb.centralSharePercent());
        assertEquals(0, otherPb.stateTopUpPercent());
        assertEquals(45, otherPb.subsidyPercent());
    }

    @Test
    void computePmfbyDeadlineAndSignRoznamcha() {
        Instant now = Instant.parse("2026-11-28T12:00:00Z");
        var urgent = CompanionDomain.computePmfbyDeadline(now.minus(60, ChronoUnit.HOURS), now);
        assertFalse(urgent.expired());
        assertTrue(urgent.urgent());
        assertEquals(12.0, urgent.remainingHours());

        var expired = CompanionDomain.computePmfbyDeadline(now.minus(80, ChronoUnit.HOURS), now);
        assertTrue(expired.expired());
        assertFalse(expired.urgent());
        assertEquals(0.0, expired.remainingHours());

        String sig1 = CompanionDomain.signRoznamcha("FARM-A", "irrigation", "Irrigated plot 1", now);
        String sig2 = CompanionDomain.signRoznamcha("FARM-A", "irrigation", "Irrigated plot 1", now);
        String sigOther = CompanionDomain.signRoznamcha("FARM-B", "irrigation", "Irrigated plot 1", now);
        assertTrue(sig1.startsWith("SIG-"));
        assertEquals(sig1, sig2);
        assertNotEquals(sig1, sigOther);
    }
}

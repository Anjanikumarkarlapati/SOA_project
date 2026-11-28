package com.agritech.companion;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

interface RoznamchaRepository extends JpaRepository<RoznamchaEntry, String> {
    List<RoznamchaEntry> findByFarmIdOrderByRecordedAtDesc(String farmId);
    List<RoznamchaEntry> findAllByOrderByRecordedAtDesc();
}

interface PmfbyEvidenceRepository extends JpaRepository<PmfbyEvidencePack, String> {
    List<PmfbyEvidencePack> findByFarmIdOrderByCreatedAtDesc(String farmId);
    List<PmfbyEvidencePack> findAllByOrderByCreatedAtDesc();
}

interface TruthVerificationRepository extends JpaRepository<TruthVerification, String> {
    List<TruthVerification> findByFarmIdOrderByVerifiedAtDesc(String farmId);
    List<TruthVerification> findAllByOrderByVerifiedAtDesc();
}

interface FarmerPreferenceRepository extends JpaRepository<FarmerPreference, String> {}

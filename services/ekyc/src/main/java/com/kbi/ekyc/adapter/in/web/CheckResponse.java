package com.kbi.ekyc.adapter.in.web;

import com.kbi.ekyc.domain.EkycCheck;
import com.kbi.ekyc.domain.EkycPolicy;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A check with what is behind it: scores and codes, never data of a person. */
record CheckResponse(
    UUID checkId,
    UUID applicationId,
    String type,
    String outcome,
    Instant checkedAt,
    String policyVersion,
    List<String> reasonCodes,
    @Nullable Evidence evidence) {
  /** What the capture showed; absent when there was nothing to check. */
  record Evidence(
      boolean chipAuthentic,
      boolean adult,
      boolean citizen,
      @Nullable Double faceMatchScore,
      @Nullable Double onboardingFaceMatchScore,
      @Nullable Double attackScore,
      @Nullable Double textConfidence,
      List<String> modelVersions,
      EkycPolicy.Thresholds thresholds) {
    static Evidence of(EkycCheck.Evidence evidence) {
      EkycCheck.Scores scores = evidence.findings();
      var earlier = evidence.onboardingMatch();
      return new Evidence(
          scores.chipAuthentic(),
          evidence.adult(),
          evidence.citizen(),
          scores.faceScore(),
          earlier == null ? null : earlier.score(),
          scores.attackScore(),
          scores.textConfidence(),
          scores.modelVersions(),
          evidence.thresholds());
    }
  }

  static CheckResponse of(EkycCheck check) {
    EkycCheck.Evidence evidence = check.evidence();
    return new CheckResponse(
        check.checkId(),
        check.applicationId(),
        check.recoveryId() == null ? "ONBOARDING" : "RECOVERY",
        check.outcome().name(),
        check.checkedAt(),
        check.policyVersion(),
        check.reasonCodes(),
        evidence == null ? null : Evidence.of(evidence));
  }
}

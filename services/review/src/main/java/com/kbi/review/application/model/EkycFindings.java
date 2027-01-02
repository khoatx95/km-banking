package com.kbi.review.application.model;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** What the eKYC check found: scores and codes. */
public record EkycFindings(
    String outcome,
    List<String> reasonCodes,
    @Nullable Double faceMatchScore,
    @Nullable Double onboardingFaceMatchScore,
    @Nullable Double attackScore,
    @Nullable Double textConfidence) {
  /** Keeps an unchangeable copy of the codes. */
  public EkycFindings {
    reasonCodes = List.copyOf(reasonCodes);
  }
}

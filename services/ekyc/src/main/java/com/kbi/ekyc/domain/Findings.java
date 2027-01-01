package com.kbi.ekyc.domain;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What the other systems answered about one capture. A part that was not asked, or that the
 * provider declined, is absent.
 *
 * @param chipAuthentic whether the security object is genuine
 * @param registered what the national identity system holds; absent when it does not know the
 *     number
 * @param nationalIdAsked false when the applicant gave no consent to ask that system
 * @param text what was read from the printed card
 * @param faceScore how alike the selfie and the portrait of the chip are, from 0 to 1
 * @param attackScore how likely the selfie is a presentation attack, from 0 to 1
 * @param modelVersions the versions of the vendor's models
 */
public record Findings(
    boolean chipAuthentic,
    @Nullable Registered registered,
    boolean nationalIdAsked,
    @Nullable CardText text,
    @Nullable Double faceScore,
    @Nullable Double attackScore,
    List<String> modelVersions) {
  /** Keeps an unchangeable copy of the versions. */
  public Findings {
    modelVersions = List.copyOf(modelVersions);
  }
}

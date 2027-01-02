package com.kbi.console.application.model;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What was found about the application of a case, as review returns it. */
public final class Findings {
  private Findings() {}

  /** The decision of risk that sent the case to review. */
  public record Risk(
      String outcome, int score, List<String> reasonCodes, String policyVersion, String simOwner) {
    /** Keeps an unchangeable copy. */
    public Risk {
      reasonCodes = List.copyOf(reasonCodes);
    }
  }

  /** The checks of the captured card and face. */
  public record Ekyc(
      String outcome,
      List<String> reasonCodes,
      @Nullable Double faceMatchScore,
      @Nullable Double onboardingFaceMatchScore,
      @Nullable Double attackScore,
      @Nullable Double textConfidence) {
    /** Keeps an unchangeable copy. */
    public Ekyc {
      reasonCodes = List.copyOf(reasonCodes);
    }
  }

  /** The result of the list checks. */
  public record Screening(String outcome, List<String> reasonCodes, List<Match> matches) {
    /** Keeps an unchangeable copy. */
    public Screening {
      reasonCodes = List.copyOf(reasonCodes);
      matches = List.copyOf(matches);
    }
  }

  /** A possible match on a list. */
  public record Match(String source, String list, String listVersion, double score, String topic) {}

  /** A file of the application that the holder of the case may open. */
  public record File(UUID fileId, String kind) {}
}

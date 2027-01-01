package com.kbi.integration.domain;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The data of the eKYC vendor capability. An image is named by single-use read grants of the
 * document service, one for each attempt.
 */
public final class Faces {
  private Faces() {}

  /** The grants of one image. */
  public record Image(List<String> grants) {
    /** Keeps an unchangeable copy. */
    public Image {
      grants = List.copyOf(grants);
    }
  }

  /** The text read from the card. */
  public record Text(Map<String, String> fields, double confidence, String modelVersion) {
    /** Keeps an unchangeable copy. */
    public Text {
      Objects.requireNonNull(fields, "fields");
      Objects.requireNonNull(modelVersion, "modelVersion");
      fields = Map.copyOf(fields);
    }
  }

  /** A score of a face comparison or of an attack detection. */
  public record Score(double score, String modelVersion) {
    /** An answer without one of these is broken. */
    public Score {
      Objects.requireNonNull(modelVersion, "modelVersion");
    }
  }
}

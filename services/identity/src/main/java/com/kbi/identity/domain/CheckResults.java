package com.kbi.identity.domain;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The results of one submission: the SIM owner check and the check of ekyc. */
public record CheckResults(
    @Nullable OwnerOutcome owner, @Nullable EkycOutcome ekyc, @Nullable UUID checkId) {

  /** No result yet. */
  public static CheckResults none() {
    return new CheckResults(null, null, null);
  }

  /** Whether both results are stored, which is when identity decides. */
  public boolean complete() {
    return owner != null && ekyc != null;
  }
}

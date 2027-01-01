package com.kbi.screening.domain;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One version of the bank's blocklist: the whole list, proposed by one person and in force once
 * another approved it.
 *
 * @param importId the import
 * @param version its number; the approved import with the highest number is in force
 * @param proposedBy who proposed it
 * @param approvedBy who approved it, once somebody did
 */
public record BlocklistImport(
    UUID importId, long version, String proposedBy, @Nullable String approvedBy) {
  /** Refuses an approval that may not happen. */
  public void requireApprovableBy(String person) {
    if (approvedBy != null) {
      throw new RefusedException(Refusal.NOT_PENDING);
    }
    if (proposedBy.equals(person)) {
      throw new RefusedException(Refusal.SAME_PERSON);
    }
  }
}

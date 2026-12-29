package com.kbi.screening.adapter.in.web;

import com.kbi.screening.domain.ListVersion;
import com.kbi.screening.domain.PossibleMatch;
import com.kbi.screening.domain.Screening;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A screening with what it found. */
record CheckResponse(
    UUID checkId,
    UUID applicationId,
    String outcome,
    Instant checkedAt,
    String policyVersion,
    List<String> reasonCodes,
    List<ListVersion> lists,
    List<PossibleMatch> matches) {
  static CheckResponse of(Screening screening) {
    return new CheckResponse(
        screening.checkId(),
        screening.applicationId(),
        screening.outcome().name(),
        screening.checkedAt(),
        screening.policyVersion(),
        screening.reasonCodes(),
        screening.lists(),
        screening.matches());
  }
}

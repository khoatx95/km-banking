package com.kbi.review.application.model;

import com.kbi.review.domain.ReviewCase;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A case with what the reviewer decides from; no value of the applicant. */
public record CaseDetails(
    ReviewCase reviewCase,
    @Nullable RiskFindings risk,
    @Nullable EkycFindings ekyc,
    @Nullable ScreeningFindings screening,
    List<FileRef> files) {
  /** Keeps an unchangeable copy of the files. */
  public CaseDetails {
    files = List.copyOf(files);
  }
}

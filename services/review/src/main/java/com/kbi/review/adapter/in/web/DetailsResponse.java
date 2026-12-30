package com.kbi.review.adapter.in.web;

import com.kbi.review.application.model.CaseDetails;
import com.kbi.review.application.model.EkycFindings;
import com.kbi.review.application.model.FileRef;
import com.kbi.review.application.model.RiskFindings;
import com.kbi.review.application.model.ScreeningFindings;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A case with what the reviewer decides from. The identity number is masked and images are named
 * only: opening either is a request of its own (PRD-001 FR-034).
 */
record DetailsResponse(
    CaseResponse reviewCase,
    String identityNumber,
    @Nullable RiskFindings risk,
    @Nullable EkycFindings ekyc,
    @Nullable ScreeningFindings screening,
    List<FileRef> files) {
  private static final String MASKED = "************";

  static DetailsResponse of(CaseDetails details, String reviewer) {
    return new DetailsResponse(
        CaseResponse.of(details.reviewCase(), reviewer),
        MASKED,
        details.risk(),
        details.ekyc(),
        details.screening(),
        details.files());
  }
}

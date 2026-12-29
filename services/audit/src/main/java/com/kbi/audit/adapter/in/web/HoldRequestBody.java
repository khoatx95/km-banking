package com.kbi.audit.adapter.in.web;

import com.kbi.audit.domain.HoldChange;
import com.kbi.audit.domain.HoldReason;
import com.kbi.audit.domain.HoldTerms;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

/** A request to place or lift a hold. */
public record HoldRequestBody(
    @NotNull UUID applicationId,
    @NotNull HoldChange change,
    @NotNull HoldReason reasonCode,
    @NotNull @Pattern(regexp = "[A-Z0-9][A-Z0-9./-]{2,59}") String caseReference) {

  HoldTerms terms() {
    return new HoldTerms(change, reasonCode, caseReference);
  }
}

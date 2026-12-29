package com.kbi.audit.adapter.in.web;

import com.kbi.audit.application.model.HoldView;
import com.kbi.audit.domain.LegalHoldRequest;
import com.kbi.audit.domain.Signoff;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A request and how far it has come. */
public record HoldResponse(
    UUID requestId,
    UUID applicationId,
    String change,
    String reasonCode,
    String caseReference,
    String status,
    String requestedBy,
    Instant requestedAt,
    @Nullable String confirmedBy,
    @Nullable Instant confirmedAt,
    List<String> awaitedServices) {

  static HoldResponse of(HoldView view) {
    LegalHoldRequest request = view.request();
    Signoff confirmed = request.confirmed();
    return new HoldResponse(
        request.id(),
        request.applicationId(),
        request.terms().change().name(),
        request.terms().reason().name(),
        request.terms().caseReference(),
        view.status(),
        request.requested().person(),
        request.requested().at(),
        confirmed == null ? null : confirmed.person(),
        confirmed == null ? null : confirmed.at(),
        view.awaited().stream().sorted().toList());
  }
}

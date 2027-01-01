package com.kbi.review.adapter.in.web;

import com.kbi.review.application.port.in.CaseUseCase;
import com.kbi.review.application.port.in.QueueUseCase;
import com.kbi.review.domain.Reason;
import com.kbi.review.domain.Refusal;
import com.kbi.review.domain.RefusedException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.security.Principal;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The queue and the steps of reviewers; the reviewer is the subject of the token. */
@RestController
class CaseController {
  private final QueueUseCase queue;
  private final CaseUseCase cases;

  CaseController(QueueUseCase queue, CaseUseCase cases) {
    this.queue = queue;
    this.cases = cases;
  }

  @GetMapping("/v1/cases")
  QueueResponse queue(
      @RequestParam(required = false) @Nullable UUID cursor,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
      Principal reviewer) {
    return QueueResponse.of(queue.queue(cursor, limit), reviewer.getName());
  }

  @GetMapping("/v1/cases/{caseId}")
  DetailsResponse details(@PathVariable UUID caseId, Principal reviewer) {
    return DetailsResponse.of(queue.details(caseId), reviewer.getName());
  }

  @PostMapping("/v1/cases/{caseId}/assignment")
  CaseResponse claim(@PathVariable UUID caseId, Principal reviewer) {
    String name = reviewer.getName();
    return CaseResponse.of(cases.claim(caseId, name), name);
  }

  @DeleteMapping("/v1/cases/{caseId}/assignment")
  CaseResponse release(@PathVariable UUID caseId, Principal reviewer) {
    String name = reviewer.getName();
    return CaseResponse.of(cases.release(caseId, name), name);
  }

  @PostMapping("/v1/cases/{caseId}/proposal")
  CaseResponse propose(
      @PathVariable UUID caseId, @Valid @RequestBody ProposalBody body, Principal reviewer) {
    Reason reason =
        Reason.of(body.reason()).orElseThrow(() -> new RefusedException(Refusal.UNREADABLE));
    String name = reviewer.getName();
    return CaseResponse.of(cases.propose(caseId, name, body.outcome(), reason), name);
  }

  @PostMapping("/v1/cases/{caseId}/confirmation")
  CaseResponse answer(
      @PathVariable UUID caseId, @Valid @RequestBody ConfirmationBody body, Principal reviewer) {
    String name = reviewer.getName();
    return CaseResponse.of(cases.answer(caseId, name, body.agreed()), name);
  }
}

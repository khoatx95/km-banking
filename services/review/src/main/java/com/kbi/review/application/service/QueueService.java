package com.kbi.review.application.service;

import com.kbi.review.application.model.CaseDetails;
import com.kbi.review.application.model.EkycFindings;
import com.kbi.review.application.model.QueuePage;
import com.kbi.review.application.model.RiskFindings;
import com.kbi.review.application.model.ScreeningFindings;
import com.kbi.review.application.port.in.LatenessUseCase;
import com.kbi.review.application.port.in.QueueUseCase;
import com.kbi.review.application.port.out.Cases;
import com.kbi.review.application.port.out.Files;
import com.kbi.review.application.port.out.Findings;
import com.kbi.review.application.port.out.Signals;
import com.kbi.review.application.port.out.UnitOfWork;
import com.kbi.review.domain.Refusal;
import com.kbi.review.domain.RefusedException;
import com.kbi.review.domain.ReviewCase;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The queue, the cases in it and how late they are. */
public class QueueService implements QueueUseCase, LatenessUseCase {
  /** What the queue service reads from and measures through. */
  public record Ports(
      UnitOfWork unitOfWork, Cases cases, Findings findings, Files files, Signals signals) {}

  private final Ports ports;
  private final Clock clock;

  /** Creates the service from its collaborators. */
  public QueueService(Ports ports, Clock clock) {
    this.ports = ports;
    this.clock = clock;
  }

  @Override
  public QueuePage queue(@Nullable UUID after, int limit) {
    List<ReviewCase> found =
        ports.unitOfWork().execute(() -> ports.cases().queue(after, limit + 1));
    if (found.size() <= limit) {
      return new QueuePage(found, null);
    }
    List<ReviewCase> page = found.subList(0, limit);
    return new QueuePage(page, page.getLast().caseId());
  }

  @Override
  public CaseDetails details(UUID caseId) {
    ReviewCase found =
        ports
            .unitOfWork()
            .execute(() -> ports.cases().find(caseId))
            .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
    UUID applicationId = found.applicationId();
    UUID decisionId = found.decisionId();
    RiskFindings risk =
        decisionId == null ? null : ports.findings().risk(applicationId, decisionId).orElse(null);
    return new CaseDetails(
        found,
        risk,
        ekyc(applicationId, risk),
        screening(applicationId, risk),
        ports.files().list(applicationId));
  }

  @Override
  public void measureLateness() {
    ports.signals().late(ports.unitOfWork().execute(() -> ports.cases().late(clock.instant())));
  }

  private @Nullable EkycFindings ekyc(UUID applicationId, @Nullable RiskFindings risk) {
    UUID check = risk == null ? null : risk.ekycCheckId();
    return check == null ? null : ports.findings().ekyc(applicationId, check).orElse(null);
  }

  private @Nullable ScreeningFindings screening(UUID applicationId, @Nullable RiskFindings risk) {
    UUID check = risk == null ? null : risk.screeningCheckId();
    return check == null ? null : ports.findings().screening(applicationId, check).orElse(null);
  }
}

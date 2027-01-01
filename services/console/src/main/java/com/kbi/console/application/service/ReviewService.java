package com.kbi.console.application.service;

import com.kbi.console.application.model.CaseDetails;
import com.kbi.console.application.model.CaseSummary;
import com.kbi.console.application.model.Identity;
import com.kbi.console.application.model.OpenedFile;
import com.kbi.console.application.model.Page;
import com.kbi.console.application.port.in.ReviewUseCase;
import com.kbi.console.application.port.out.Reviews;
import com.kbi.console.domain.Reason;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Review steps, each with a token of the person that reaches review only. */
public class ReviewService implements ReviewUseCase {
  private static final String AUDIENCE = "review";

  private final SessionService sessions;
  private final Reviews reviews;

  /** Creates the service. */
  public ReviewService(SessionService sessions, Reviews reviews) {
    this.sessions = sessions;
    this.reviews = reviews;
  }

  @Override
  public Page<CaseSummary> queue(String sessionId, @Nullable String cursor) {
    return reviews.queue(token(sessionId), cursor);
  }

  @Override
  public CaseDetails details(String sessionId, UUID caseId) {
    return reviews.details(token(sessionId), caseId);
  }

  @Override
  public void take(String sessionId, UUID caseId) {
    reviews.take(token(sessionId), caseId);
  }

  @Override
  public void release(String sessionId, UUID caseId) {
    reviews.release(token(sessionId), caseId);
  }

  @Override
  public void propose(String sessionId, UUID caseId, Reason reason) {
    reviews.propose(token(sessionId), caseId, reason.outcome().name(), reason.code());
  }

  @Override
  public void confirm(String sessionId, UUID caseId, boolean agreed) {
    reviews.confirm(token(sessionId), caseId, agreed);
  }

  @Override
  public Identity openIdentity(String sessionId, UUID caseId) {
    return reviews.openIdentity(token(sessionId), caseId);
  }

  @Override
  public OpenedFile openFile(String sessionId, UUID caseId, UUID fileId) {
    return reviews.openFile(token(sessionId), caseId, fileId);
  }

  private String token(String sessionId) {
    return sessions.tokenFor(sessionId, AUDIENCE);
  }
}

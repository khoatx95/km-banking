package com.kbi.console.adapter.out.client;

import com.kbi.console.application.model.CaseDetails;
import com.kbi.console.application.model.CaseSummary;
import com.kbi.console.application.model.Findings;
import com.kbi.console.application.model.Identity;
import com.kbi.console.application.model.OpenedFile;
import com.kbi.console.application.model.Page;
import com.kbi.console.application.port.out.Reviews;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The review service over its API. */
public class ReviewClient implements Reviews {
  private static final String CASES = "/v1/cases/";

  private final ServiceCalls review;

  /** Creates the client. */
  public ReviewClient(ServiceCalls review) {
    this.review = review;
  }

  @Override
  public Page<CaseSummary> queue(String token, @Nullable String cursor) {
    String query = cursor == null ? "" : "?" + Calls.encoded(Map.of("cursor", cursor));
    Queue queue = review.get(token, "/v1/cases" + query, Queue.class);
    return new Page<>(queue.items(), queue.nextCursor());
  }

  @Override
  public CaseDetails details(String token, UUID caseId) {
    Details details = review.get(token, CASES + caseId, Details.class);
    return new CaseDetails(
        details.reviewCase(),
        details.identityNumber(),
        details.risk(),
        details.ekyc(),
        details.screening(),
        details.files());
  }

  @Override
  public void take(String token, UUID caseId) {
    review.post(token, CASES + caseId + "/assignment", null);
  }

  @Override
  public void release(String token, UUID caseId) {
    review.delete(token, CASES + caseId + "/assignment");
  }

  @Override
  public void propose(String token, UUID caseId, String outcome, String reason) {
    review.post(token, CASES + caseId + "/proposal", Map.of("outcome", outcome, "reason", reason));
  }

  @Override
  public void confirm(String token, UUID caseId, boolean agreed) {
    review.post(token, CASES + caseId + "/confirmation", Map.of("agreed", agreed));
  }

  @Override
  public Identity openIdentity(String token, UUID caseId) {
    return review.post(token, CASES + caseId + "/identity-openings", null, Identity.class);
  }

  @Override
  public OpenedFile openFile(String token, UUID caseId, UUID fileId) {
    Answer answer = review.content(token, CASES + caseId + "/files/" + fileId + "/openings");
    return new OpenedFile(answer.contentType(), answer.body());
  }

  /** The waiting cases as review sends them. */
  record Queue(List<CaseSummary> items, @Nullable String nextCursor) {}

  /** A case with its findings as review sends it. */
  record Details(
      CaseSummary reviewCase,
      String identityNumber,
      Findings.@Nullable Risk risk,
      Findings.@Nullable Ekyc ekyc,
      Findings.@Nullable Screening screening,
      List<Findings.File> files) {}
}

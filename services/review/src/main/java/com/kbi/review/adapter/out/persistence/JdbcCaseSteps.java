package com.kbi.review.adapter.out.persistence;

import com.kbi.review.application.port.out.CaseSteps;
import com.kbi.review.domain.CaseStatus;
import com.kbi.review.domain.Proposal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Assignments, proposals and the status of cases in PostgreSQL. */
public class JdbcCaseSteps implements CaseSteps {
  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcCaseSteps(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void assigned(UUID caseId, String reviewer, Instant at) {
    jdbc.sql(
            "insert into case_assignment (assignment_id, case_id, reviewer, assigned_at) values"
                + " (:id, :case, :reviewer, :at)")
        .param("id", UUID.randomUUID())
        .param("case", caseId)
        .param("reviewer", reviewer)
        .param("at", Columns.timestamp(at))
        .update();
  }

  @Override
  public void released(UUID caseId, Instant at) {
    jdbc.sql(
            "update case_assignment set released_at = :at, updated_at = now() where case_id ="
                + " :case and released_at is null")
        .param("case", caseId)
        .param("at", Columns.timestamp(at))
        .update();
  }

  @Override
  public void proposed(UUID caseId, Proposal proposal) {
    jdbc.sql(
            "insert into case_proposal (proposal_id, case_id, reason_code, proposer, proposed_at)"
                + " values (:id, :case, :reason, :proposer, :at)")
        .param("id", UUID.randomUUID())
        .param("case", caseId)
        .param("reason", proposal.reason().code())
        .param("proposer", proposal.proposer())
        .param("at", Columns.timestamp(proposal.proposedAt()))
        .update();
  }

  @Override
  public void answered(UUID caseId, String confirmer, boolean agreed, Instant at) {
    jdbc.sql(
            "update case_proposal set confirmer = :confirmer, agreed = :agreed, answered_at = :at,"
                + " updated_at = now() where case_id = :case and answered_at is null")
        .param("case", caseId)
        .param("confirmer", confirmer)
        .param("agreed", agreed)
        .param("at", Columns.timestamp(at))
        .update();
  }

  @Override
  public void status(UUID caseId, CaseStatus status, Instant at) {
    jdbc.sql("update review_case set status = :status, updated_at = :at where case_id = :case")
        .param("case", caseId)
        .param("status", status.name())
        .param("at", Columns.timestamp(at))
        .update();
  }
}

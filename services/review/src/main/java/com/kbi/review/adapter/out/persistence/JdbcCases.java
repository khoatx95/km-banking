package com.kbi.review.adapter.out.persistence;

import com.kbi.review.application.port.out.Cases;
import com.kbi.review.domain.RecoveryReview;
import com.kbi.review.domain.ReviewCase;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The cases in PostgreSQL, each with who holds it and what is proposed. */
public class JdbcCases implements Cases {
  private static final String COLUMNS =
      "select c.case_id, c.application_id, c.command_id, c.decision_id, c.priority,"
          + " c.risk_reasons, c.status, c.opened_at, c.due_at, a.reviewer, p.reason_code,"
          + " p.proposer, p.proposed_at, c.recovery_id, c.check_id, c.objection_source,"
          + " c.objection_at, c.objection_during_wait, c.objection_staff"
          + " from review_case c left join case_assignment a on"
          + " a.case_id = c.case_id and a.released_at is null left join case_proposal p on"
          + " p.case_id = c.case_id and (p.answered_at is null or p.agreed)";

  private static final String FIRST_OF_QUEUE =
      COLUMNS
          + " where c.status in ('OPEN', 'PROPOSED')"
          + " order by c.priority, c.opened_at, c.case_id limit :limit";

  private static final String REST_OF_QUEUE =
      COLUMNS
          + " where c.status in ('OPEN', 'PROPOSED') and (c.priority, c.opened_at, c.case_id) >"
          + " (select priority, opened_at, case_id from review_case where case_id = :after)"
          + " order by c.priority, c.opened_at, c.case_id limit :limit";

  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcCases(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void open(ReviewCase opened) {
    Map<String, @Nullable Object> values = new HashMap<>();
    values.put("case", opened.caseId());
    values.put("application", opened.applicationId());
    values.put("command", opened.commandId());
    values.put("decision", opened.decisionId());
    values.put("priority", opened.priority().name());
    values.put("reasons", String.join(",", opened.riskReasons()));
    values.put("status", opened.status().name());
    values.put("opened", Columns.timestamp(opened.openedAt()));
    values.put("due", Columns.timestamp(opened.dueAt()));
    write(opened.recovery(), values);
    jdbc.sql(
            "insert into review_case (case_id, application_id, command_id, decision_id, priority,"
                + " risk_reasons, status, opened_at, due_at, recovery_id, check_id,"
                + " objection_source, objection_at, objection_during_wait, objection_staff)"
                + " values (:case, :application, :command, :decision, :priority, :reasons,"
                + " :status, :opened, :due, cast(:recovery as uuid), cast(:checked as uuid),"
                + " :source, cast(:objected as timestamptz), cast(:during as boolean), :staff)")
        .params(values)
        .update();
  }

  private static void write(
      @Nullable RecoveryReview recovery, Map<String, @Nullable Object> values) {
    var objection = recovery == null ? null : recovery.objection();
    values.put("recovery", recovery == null ? null : recovery.recoveryId());
    values.put("checked", recovery == null ? null : recovery.checkId());
    values.put("source", objection == null ? null : objection.source().name());
    values.put("objected", objection == null ? null : Columns.timestamp(objection.at()));
    values.put("during", objection == null ? null : objection.duringWait());
    values.put("staff", objection == null ? null : objection.staff());
  }

  @Override
  public Optional<ReviewCase> find(UUID caseId) {
    return jdbc.sql(COLUMNS + " where c.case_id = :case")
        .param("case", caseId)
        .query((row, number) -> CaseRows.reviewCase(row))
        .optional();
  }

  @Override
  public Optional<ReviewCase> lock(UUID caseId) {
    // Locked first and read by a second statement, which sees what the other transaction wrote.
    jdbc.sql("select case_id from review_case where case_id = :case for update")
        .param("case", caseId)
        .query(UUID.class)
        .optional();
    return find(caseId);
  }

  @Override
  public Optional<ReviewCase> answering(UUID applicationId, UUID commandId) {
    return jdbc.sql(COLUMNS + " where c.application_id = :application and c.command_id = :command")
        .param("application", applicationId)
        .param("command", commandId)
        .query((row, number) -> CaseRows.reviewCase(row))
        .optional();
  }

  @Override
  public List<ReviewCase> waitingFor(UUID recoveryId) {
    jdbc.sql(
            "select case_id from review_case where recovery_id = :recovery and status in"
                + " ('OPEN', 'PROPOSED') for update")
        .param("recovery", recoveryId)
        .query(UUID.class)
        .list();
    return jdbc.sql(
            COLUMNS + " where c.recovery_id = :recovery and c.status in ('OPEN', 'PROPOSED')")
        .param("recovery", recoveryId)
        .query((row, number) -> CaseRows.reviewCase(row))
        .list();
  }

  @Override
  public List<ReviewCase> waiting(UUID applicationId) {
    jdbc.sql(
            "select case_id from review_case where application_id = :application and status in"
                + " ('OPEN', 'PROPOSED') for update")
        .param("application", applicationId)
        .query(UUID.class)
        .list();
    return jdbc.sql(
            COLUMNS + " where c.application_id = :application and c.status in ('OPEN', 'PROPOSED')")
        .param("application", applicationId)
        .query((row, number) -> CaseRows.reviewCase(row))
        .list();
  }

  @Override
  public List<ReviewCase> queue(@Nullable UUID after, int limit) {
    var statement =
        after == null ? jdbc.sql(FIRST_OF_QUEUE) : jdbc.sql(REST_OF_QUEUE).param("after", after);
    return statement.param("limit", limit).query((row, number) -> CaseRows.reviewCase(row)).list();
  }

  @Override
  public int late(Instant at) {
    return jdbc.sql(
            "select count(*) from review_case where status in ('OPEN', 'PROPOSED') and due_at <="
                + " :at")
        .param("at", Columns.timestamp(at))
        .query(Integer.class)
        .single();
  }
}

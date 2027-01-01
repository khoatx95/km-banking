package com.kbi.onboarding.adapter.out.persistence;

import com.kbi.onboarding.application.port.out.Workflows;
import com.kbi.onboarding.domain.ApplicationStatus;
import com.kbi.onboarding.domain.Transition;
import com.kbi.onboarding.domain.Workflow;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The applications in PostgreSQL. */
public class JdbcWorkflows implements Workflows {
  private static final String SELECT =
      "select application_id, subject_id, device_thumbprint, workflow_version, status,"
          + " reason_code, status_sequence, consents, passkey_registered, ekyc_check_id,"
          + " screening_check_id, screened_at, phone_owner, decision_id, decision_made,"
          + " signed_terms_digest,"
          + " (select terms_version from terms_acceptance t where t.application_id ="
          + " w.application_id and t.status_sequence = w.status_sequence) as accepted_version,"
          + " (select terms_digest from terms_acceptance t where t.application_id ="
          + " w.application_id and t.status_sequence = w.status_sequence) as accepted_digest"
          + " from application_workflow w";

  private final JdbcClient jdbc;
  private final WorkflowRows rows = new WorkflowRows();

  /** Creates the jdbc workflows from its collaborators. */
  public JdbcWorkflows(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Workflow> find(UUID applicationId) {
    return jdbc.sql(SELECT + " where application_id = :id")
        .param("id", applicationId)
        .query(rows)
        .optional();
  }

  @Override
  public Optional<Workflow> lock(UUID applicationId) {
    return jdbc.sql(SELECT + " where application_id = :id for update")
        .param("id", applicationId)
        .query(rows)
        .optional();
  }

  @Override
  public Optional<Workflow> lockOpen(UUID subjectId) {
    return jdbc.sql(
            SELECT
                + " where subject_id = :subject and status not in ('COMPLETED', 'REJECTED',"
                + " 'EXPIRED', 'CANCELLED', 'FAILED') for update")
        .param("subject", subjectId)
        .query(rows)
        .optional();
  }

  @Override
  public void add(Workflow workflow, Instant now) {
    jdbc.sql(
            "insert into application_workflow (application_id, subject_id, device_thumbprint,"
                + " workflow_version, status, status_sequence, consents, passkey_registered,"
                + " decision_made, status_since, row_version, created_at, updated_at, created_by,"
                + " updated_by) values (:id, :subject, :device, :version, :status, 0, '', false,"
                + " false, :now, 0, :now, :now, 'customer', 'customer')")
        .param("id", workflow.id())
        .param("subject", workflow.identity().subjectId())
        .param("device", workflow.identity().deviceThumbprint())
        .param("version", workflow.identity().version())
        .param("status", workflow.status().name())
        .param("now", Columns.timestamp(now))
        .update();
  }

  @Override
  public void save(Workflow workflow, Instant now) {
    jdbc.sql(
            "update application_workflow set status_since = case when status = :status then"
                + " status_since else :now end, status = :status, reason_code = :reason,"
                + " status_sequence = :sequence, consents = :consents, passkey_registered ="
                + " :passkey, ekyc_check_id = :ekyc, screening_check_id = :screening,"
                + " screened_at = :screened, phone_owner = :owner, decision_id = :decision,"
                + " decision_made = :decided, signed_terms_digest = :digest, row_version ="
                + " row_version + 1, updated_at = :now, updated_by = 'onboarding' where"
                + " application_id = :id")
        .params(values(workflow, now))
        .update();
  }

  @Override
  public long inStatusSince(ApplicationStatus status, Instant before) {
    return jdbc.sql(
            "select count(*) from application_workflow where status = :status and status_since <="
                + " :before")
        .param("status", status.name())
        .param("before", Columns.timestamp(before))
        .query(Long.class)
        .single();
  }

  @Override
  public void moved(UUID applicationId, Transition transition, Instant now) {
    history(
        applicationId,
        transition.from().name(),
        transition.event().code(),
        transition.to().name(),
        null,
        now);
  }

  @Override
  public void ignored(Workflow workflow, String event, String why, Instant now) {
    history(workflow.id(), workflow.status().name(), event, null, why, now);
  }

  private void history(
      UUID applicationId,
      String from,
      String event,
      @Nullable String to,
      @Nullable String ignored,
      Instant now) {
    jdbc.sql(
            "insert into workflow_transition (transition_id, application_id, from_status,"
                + " event_code, to_status, ignored_reason, occurred_at) values (:transition, :id,"
                + " :from, :event, :to, :ignored, :now)")
        .param("transition", UUID.randomUUID())
        .param("id", applicationId)
        .param("from", from)
        .param("event", event)
        .param("to", to)
        .param("ignored", ignored)
        .param("now", Columns.timestamp(now))
        .update();
  }

  private static Map<String, @Nullable Object> values(Workflow workflow, Instant now) {
    var checks = workflow.checks();
    Map<String, @Nullable Object> values = new LinkedHashMap<>();
    values.put("id", workflow.id());
    values.put("status", workflow.status().name());
    values.put("reason", workflow.reason());
    values.put("sequence", workflow.sequence());
    values.put(
        "consents", String.join(",", workflow.steps().consents().stream().sorted().toList()));
    values.put("passkey", workflow.steps().passkeyRegistered());
    values.put("ekyc", checks.ekycCheckId());
    values.put("screening", checks.screeningCheckId());
    values.put("screened", Columns.timestamp(checks.screenedAt()));
    values.put("owner", checks.phoneOwner());
    values.put("decision", checks.decisionId());
    values.put("decided", checks.decisionMade());
    values.put("digest", checks.signedTermsDigest());
    values.put("now", Columns.timestamp(now));
    return values;
  }
}

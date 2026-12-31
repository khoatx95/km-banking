package com.kbi.onboarding.adapter.out.persistence;

import com.kbi.onboarding.domain.ApplicationStatus;
import com.kbi.onboarding.domain.Checks;
import com.kbi.onboarding.domain.Steps;
import com.kbi.onboarding.domain.Terms;
import com.kbi.onboarding.domain.Workflow;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.RowMapper;

/** Reads a row of the workflow table. */
final class WorkflowRows implements RowMapper<Workflow> {
  @Override
  public Workflow mapRow(ResultSet row, int number) throws SQLException {
    return new Workflow(
        new Workflow.Identity(
            row.getObject("application_id", UUID.class),
            row.getObject("subject_id", UUID.class),
            row.getString("device_thumbprint"),
            row.getInt("workflow_version")),
        ApplicationStatus.valueOf(row.getString("status")),
        row.getString("reason_code"),
        row.getLong("status_sequence"),
        steps(row),
        checks(row),
        accepted(row));
  }

  private static @Nullable Terms accepted(ResultSet row) throws SQLException {
    String version = row.getString("accepted_version");
    return version == null ? null : new Terms(version, row.getString("accepted_digest"));
  }

  private static Steps steps(ResultSet row) throws SQLException {
    return new Steps(
        Arrays.stream(row.getString("consents").split(",", -1))
            .filter(consent -> !consent.isEmpty())
            .collect(Collectors.toSet()),
        row.getBoolean("passkey_registered"));
  }

  private static Checks checks(ResultSet row) throws SQLException {
    OffsetDateTime screened = row.getObject("screened_at", OffsetDateTime.class);
    return new Checks(
        row.getObject("ekyc_check_id", UUID.class),
        row.getObject("screening_check_id", UUID.class),
        screened == null ? null : screened.toInstant(),
        row.getString("phone_owner"),
        row.getObject("decision_id", UUID.class),
        row.getBoolean("decision_made"),
        row.getString("signed_terms_digest"));
  }
}

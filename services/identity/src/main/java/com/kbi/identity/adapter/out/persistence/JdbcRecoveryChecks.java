package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.port.out.RecoveryChecks;
import com.kbi.identity.domain.CheckResults;
import com.kbi.identity.domain.EkycOutcome;
import com.kbi.identity.domain.OwnerOutcome;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The results of the submissions. */
public class JdbcRecoveryChecks implements RecoveryChecks {
  private final JdbcClient jdbc;

  /** Creates it from its collaborators. */
  public JdbcRecoveryChecks(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  private static final String NEWEST =
      " where recovery_id = :id and submission = (select max(submission) from recovery_check"
          + " where recovery_id = :id)";

  @Override
  public void submitted(UUID recoveryId, long submission) {
    jdbc.sql("insert into recovery_check (recovery_id, submission) values (:id, :submission)")
        .param("id", recoveryId)
        .param("submission", submission)
        .update();
  }

  @Override
  public CheckResults results(UUID recoveryId) {
    return jdbc.sql(
            "select owner_outcome, ekyc_outcome, ekyc_check_id from recovery_check" + NEWEST)
        .param("id", recoveryId)
        .query((row, number) -> {
          String owner = row.getString("owner_outcome");
          String ekyc = row.getString("ekyc_outcome");
          return new CheckResults(
              owner == null ? null : OwnerOutcome.valueOf(owner),
              ekyc == null ? null : EkycOutcome.valueOf(ekyc),
              row.getObject("ekyc_check_id", UUID.class));
        })
        .optional()
        .orElseGet(CheckResults::none);
  }

  @Override
  public void ownerChecked(UUID recoveryId, OwnerOutcome outcome) {
    jdbc.sql("update recovery_check set owner_outcome = :outcome, updated_at = now()" + NEWEST)
        .param("id", recoveryId)
        .param("outcome", outcome.name())
        .update();
  }

  @Override
  public void ekycChecked(UUID recoveryId, EkycOutcome outcome, UUID checkId) {
    jdbc.sql(
            "update recovery_check set ekyc_outcome = :outcome, ekyc_check_id = :check,"
                + " updated_at = now()"
                + NEWEST)
        .param("id", recoveryId)
        .param("outcome", outcome.name())
        .param("check", checkId)
        .update();
  }
}

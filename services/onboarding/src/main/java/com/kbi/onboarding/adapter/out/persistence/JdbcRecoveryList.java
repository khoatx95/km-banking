package com.kbi.onboarding.adapter.out.persistence;

import com.kbi.onboarding.application.model.Position;
import com.kbi.onboarding.application.model.RecoveryEntry;
import com.kbi.onboarding.application.port.out.RecoveryList;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The applications in manual recovery, read from PostgreSQL. */
public class JdbcRecoveryList implements RecoveryList {
  private static final String SELECT =
      "select application_id, status_since, reason_code from application_workflow where status ="
          + " 'MANUAL_RECOVERY'";
  private static final String ORDER = " order by status_since, application_id limit :limit";

  private final JdbcClient jdbc;

  /** Creates the jdbc recovery list from its collaborators. */
  public JdbcRecoveryList(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<RecoveryEntry> waiting(@Nullable Position after, int limit) {
    var query =
        after == null
            ? jdbc.sql(SELECT + ORDER)
            : jdbc.sql(SELECT + " and (status_since, application_id) > (:since, :after)" + ORDER)
                .param("since", Columns.timestamp(after.since()))
                .param("after", after.applicationId());
    return query
        .param("limit", limit)
        .query((row, number) ->
            new RecoveryEntry(
                row.getObject("application_id", UUID.class),
                row.getObject("status_since", OffsetDateTime.class).toInstant(),
                row.getString("reason_code")))
        .list();
  }
}

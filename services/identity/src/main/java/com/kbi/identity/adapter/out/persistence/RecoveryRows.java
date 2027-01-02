package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.domain.Objection;
import com.kbi.identity.domain.Recovery;
import com.kbi.identity.domain.RecoveryStatus;
import com.kbi.identity.domain.ReviewDecision;
import com.kbi.identity.domain.WarningSign;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Reads a row of a recovery. */
final class RecoveryRows {
  private RecoveryRows() {}

  static Recovery recovery(ResultSet row, int number) throws SQLException {
    var account =
        new Recovery.Account(
            row.getObject("subject_id", UUID.class), row.getObject("application_id", UUID.class));
    var state =
        new Recovery.State(
            RecoveryStatus.valueOf(row.getString("status")),
            row.getLong("status_version"),
            row.getTimestamp("status_since").toInstant());
    Timestamp confirmed = row.getTimestamp("confirmed_at");
    String decision = row.getString("review_outcome");
    return new Recovery(
        row.getObject("recovery_id", UUID.class),
        account,
        state,
        signs(row),
        confirmed == null ? null : confirmed.toInstant(),
        objection(row),
        row.getObject("consent_id", UUID.class),
        decision == null ? null : ReviewDecision.valueOf(decision));
  }

  private static Set<WarningSign> signs(ResultSet row) throws SQLException {
    Set<WarningSign> signs = EnumSet.noneOf(WarningSign.class);
    if (row.getBoolean("sign_other_device")) {
      signs.add(WarningSign.OTHER_DEVICE);
    }
    if (row.getBoolean("sign_repeated")) {
      signs.add(WarningSign.REPEATED);
    }
    if (row.getBoolean("sign_every_case")) {
      signs.add(WarningSign.EVERY_CASE);
    }
    return signs;
  }

  private static @Nullable Objection objection(ResultSet row) throws SQLException {
    String source = row.getString("objection_source");
    return source == null
        ? null
        : new Objection(
            Objection.Source.valueOf(source),
            row.getTimestamp("objection_at").toInstant(),
            row.getBoolean("objection_during_wait"),
            row.getString("objection_staff"));
  }
}

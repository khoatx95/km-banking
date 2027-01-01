package com.kbi.review.adapter.out.persistence;

import com.kbi.review.domain.CaseStatus;
import com.kbi.review.domain.Priority;
import com.kbi.review.domain.Proposal;
import com.kbi.review.domain.Reason;
import com.kbi.review.domain.ReviewCase;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Reads a case from the row of the query of {@link JdbcCases}. */
final class CaseRows {
  private CaseRows() {}

  static ReviewCase reviewCase(ResultSet row) throws SQLException {
    return new ReviewCase(
        row.getObject("case_id", UUID.class),
        row.getObject("application_id", UUID.class),
        row.getObject("command_id", UUID.class),
        row.getObject("decision_id", UUID.class),
        Priority.valueOf(row.getString("priority")),
        Arrays.stream(row.getString("risk_reasons").split(",", -1))
            .filter(code -> !code.isEmpty())
            .toList(),
        CaseStatus.valueOf(row.getString("status")),
        Columns.instant(row.getTimestamp("opened_at")),
        Columns.instant(row.getTimestamp("due_at")),
        row.getString("reviewer"),
        proposal(row));
  }

  private static @Nullable Proposal proposal(ResultSet row) throws SQLException {
    String code = row.getString("reason_code");
    if (code == null) {
      return null;
    }
    Timestamp at = row.getTimestamp("proposed_at");
    Reason reason =
        Reason.of(code)
            .orElseThrow(() -> new IllegalStateException("a stored reason is not known"));
    return new Proposal(reason, row.getString("proposer"), Columns.instant(at));
  }
}

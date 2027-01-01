package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.port.out.Challenges;
import com.kbi.identity.domain.Challenge;
import com.kbi.identity.domain.ChallengePurpose;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Challenges in PostgreSQL; using one is a single update, so only one caller gets it. */
public class JdbcChallenges implements Challenges {
  private static final String USE =
      "update challenge set used_at = :now, updated_at = now() where used_at is null and"
          + " expires_at > :now and application_id = :application and challenge_id = ";
  private static final String RETURNING =
      " returning challenge_id, purpose, challenge_value, expires_at";

  private final JdbcClient jdbc;

  /** Creates the challenges from their collaborators. */
  public JdbcChallenges(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(Challenge challenge) {
    jdbc.sql(
            "insert into challenge (challenge_id, application_id, purpose, challenge_value,"
                + " expires_at) values (:id, :application, :purpose, :value, :expires)")
        .param("id", challenge.id())
        .param("application", challenge.applicationId())
        .param("purpose", challenge.purpose().name())
        .param("value", challenge.value())
        .param("expires", Columns.timestamp(challenge.expiresAt()))
        .update();
  }

  @Override
  public Optional<Challenge> use(UUID challengeId, UUID applicationId, Instant now) {
    return jdbc.sql(USE + ":id" + RETURNING)
        .param("id", challengeId)
        .param("application", applicationId)
        .param("now", Columns.timestamp(now))
        .query((row, number) -> read(applicationId, row))
        .optional();
  }

  @Override
  public Optional<Challenge> useLatest(UUID applicationId, ChallengePurpose purpose, Instant now) {
    return jdbc.sql(
            USE
                + "(select challenge_id from challenge where application_id = :application and"
                + " purpose = :purpose and used_at is null order by created_at desc limit 1)"
                + RETURNING)
        .param("application", applicationId)
        .param("purpose", purpose.name())
        .param("now", Columns.timestamp(now))
        .query((row, number) -> read(applicationId, row))
        .optional();
  }

  private static Challenge read(UUID applicationId, ResultSet row) throws SQLException {
    return new Challenge(
        row.getObject("challenge_id", UUID.class),
        applicationId,
        ChallengePurpose.valueOf(row.getString("purpose")),
        row.getString("challenge_value"),
        row.getTimestamp("expires_at").toInstant());
  }
}

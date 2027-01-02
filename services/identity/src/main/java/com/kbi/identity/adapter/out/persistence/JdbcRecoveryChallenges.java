package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.port.out.RecoveryChallenges;
import com.kbi.identity.domain.RecoveryChallenge;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The single-use challenges of the recoveries. */
public class JdbcRecoveryChallenges implements RecoveryChallenges {
  private final JdbcClient jdbc;

  /** Creates it from its collaborators. */
  public JdbcRecoveryChallenges(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(RecoveryChallenge challenge) {
    jdbc.sql(
            "insert into recovery_challenge (challenge_id, recovery_id, purpose, challenge_value,"
                + " expires_at, created_at) values (:id, :recovery, :purpose, :value, :expires,"
                + " clock_timestamp())")
        .param("id", challenge.id())
        .param("recovery", challenge.recoveryId())
        .param("purpose", challenge.purpose().name())
        .param("value", challenge.value())
        .param("expires", Columns.timestamp(challenge.expiresAt()))
        .update();
  }

  @Override
  public Optional<String> use(
      UUID challengeId, UUID recoveryId, RecoveryChallenge.Purpose purpose, Instant now) {
    return jdbc.sql(
            "update recovery_challenge set used_at = :now, updated_at = now() where challenge_id"
                + " = :id and recovery_id = :recovery and purpose = :purpose and used_at is null"
                + " and expires_at > :now returning challenge_value")
        .param("id", challengeId)
        .param("recovery", recoveryId)
        .param("purpose", purpose.name())
        .param("now", Columns.timestamp(now))
        .query(String.class)
        .optional();
  }

  @Override
  public Optional<String> useLatest(
      UUID recoveryId, RecoveryChallenge.Purpose purpose, Instant now) {
    return jdbc.sql(
            "update recovery_challenge set used_at = :now, updated_at = now() where challenge_id"
                + " = (select challenge_id from recovery_challenge where recovery_id = :recovery"
                + " and purpose = :purpose order by created_at desc limit 1) and used_at is null"
                + " and expires_at > :now returning challenge_value")
        .param("recovery", recoveryId)
        .param("purpose", purpose.name())
        .param("now", Columns.timestamp(now))
        .query(String.class)
        .optional();
  }
}

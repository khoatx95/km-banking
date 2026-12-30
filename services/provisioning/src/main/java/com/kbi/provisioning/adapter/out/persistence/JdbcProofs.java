package com.kbi.provisioning.adapter.out.persistence;

import com.kbi.provisioning.application.port.out.Proofs;
import com.kbi.provisioning.domain.Proof;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The evidence of the owners in PostgreSQL, the newest of each kind. */
public class JdbcProofs implements Proofs {
  private final JdbcClient jdbc;

  /** Creates the proofs from the database. */
  public JdbcProofs(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void decided(UUID applicationId, Proof.Decision decision) {
    jdbc.sql(
            "insert into application_proof (application_id, decision_id, decision_outcome,"
                + " decided_at) values (:application, :decision, :outcome, :at)"
                + " on conflict (application_id) do update set decision_id = :decision,"
                + " decision_outcome = :outcome, decided_at = :at, updated_at = now()"
                + " where application_proof.decided_at is null"
                + " or application_proof.decided_at < :at")
        .param("application", applicationId)
        .param("decision", decision.decisionId())
        .param("outcome", decision.outcome())
        .param("at", Columns.timestamp(decision.at()))
        .update();
  }

  @Override
  public void reviewed(UUID applicationId, Proof.Review review) {
    jdbc.sql(
            "insert into application_proof (application_id, review_outcome, reviewed_at)"
                + " values (:application, :outcome, :at)"
                + " on conflict (application_id) do update set review_outcome = :outcome,"
                + " reviewed_at = :at, updated_at = now()"
                + " where application_proof.reviewed_at is null"
                + " or application_proof.reviewed_at < :at")
        .param("application", applicationId)
        .param("outcome", review.outcome())
        .param("at", Columns.timestamp(review.at()))
        .update();
  }

  @Override
  public void signed(UUID applicationId, String termsDigest, Instant at) {
    jdbc.sql(
            "insert into application_proof (application_id, signed_digest, signed_at)"
                + " values (:application, :digest, :at)"
                + " on conflict (application_id) do update set signed_digest = :digest,"
                + " signed_at = :at, updated_at = now()"
                + " where application_proof.signed_at is null"
                + " or application_proof.signed_at < :at")
        .param("application", applicationId)
        .param("digest", termsDigest)
        .param("at", Columns.timestamp(at))
        .update();
  }

  @Override
  public void voided(UUID applicationId, Instant at) {
    jdbc.sql(
            "insert into application_proof (application_id, voided_at)"
                + " values (:application, :at)"
                + " on conflict (application_id) do update set voided_at = :at, updated_at = now()"
                + " where application_proof.voided_at is null"
                + " or application_proof.voided_at < :at")
        .param("application", applicationId)
        .param("at", Columns.timestamp(at))
        .update();
  }

  @Override
  public Proof of(UUID applicationId) {
    return jdbc.sql(
            "select decision_id, decision_outcome, decided_at, review_outcome, reviewed_at,"
                + " signed_digest, signed_at, voided_at from application_proof"
                + " where application_id = :application")
        .param("application", applicationId)
        .query((row, number) -> read(row))
        .optional()
        .orElse(Proof.NONE);
  }

  private static Proof read(ResultSet row) throws SQLException {
    Instant decided = optional(row.getTimestamp("decided_at"));
    Instant reviewed = optional(row.getTimestamp("reviewed_at"));
    return new Proof(
        decided == null
            ? null
            : new Proof.Decision(
                row.getObject("decision_id", UUID.class),
                row.getString("decision_outcome"),
                decided),
        reviewed == null ? null : new Proof.Review(row.getString("review_outcome"), reviewed),
        new Proof.Signature(
            row.getString("signed_digest"),
            optional(row.getTimestamp("signed_at")),
            optional(row.getTimestamp("voided_at"))));
  }

  private static @Nullable Instant optional(@Nullable Timestamp column) {
    return column == null ? null : Columns.instant(column);
  }
}

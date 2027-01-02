package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.port.out.Verifications;
import com.kbi.identity.domain.Verification;
import com.kbi.identity.domain.VerificationPurpose;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Verifications in PostgreSQL; the number and the unsent code are encrypted. */
public class JdbcVerifications implements Verifications {
  private final JdbcClient jdbc;
  private final ColumnCipher cipher;
  private final Clock clock;

  /** Creates the verifications from their collaborators. */
  public JdbcVerifications(JdbcClient jdbc, ColumnCipher cipher, Clock clock) {
    this.jdbc = jdbc;
    this.cipher = cipher;
    this.clock = clock;
  }

  @Override
  public void lockNumber(String numberHash) {
    jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:hash, 0))")
        .param("hash", numberHash)
        .query((row, number) -> 0)
        .single();
  }

  @Override
  public int sentSince(String numberHash, Instant since) {
    return jdbc.sql(
            "select count(*) from phone_verification where number_hash = :hash and created_at >"
                + " :since")
        .param("hash", numberHash)
        .param("since", Columns.timestamp(since))
        .query(Integer.class)
        .single();
  }

  @Override
  public void add(Verification verification, String numberHash, String phoneNumber, String code) {
    UUID id = verification.id();
    jdbc.sql(
            "insert into phone_verification (verification_id, number_hash, phone_cipher,"
                + " code_hash, code_cipher, expires_at, created_at, purpose) values (:id, :number,"
                + " :phone, :hash, :code, :expires, :created, :purpose)")
        .param("purpose", verification.purpose().name())
        .param("id", id)
        .param("number", numberHash)
        .param("phone", cipher.encrypt(phoneNumber, id))
        .param("hash", verification.codeHash())
        .param("code", cipher.encrypt(code, id))
        .param("expires", Columns.timestamp(verification.expiresAt()))
        .param("created", Columns.timestamp(clock.instant()))
        .update();
  }

  @Override
  public Optional<Verification> lock(UUID verificationId) {
    return jdbc.sql(
            "select code_hash, expires_at, failures, subject_id, confirmed_at, purpose from"
                + " phone_verification where verification_id = :id for update")
        .param("id", verificationId)
        .query((row, number) ->
            new Verification(
                verificationId,
                row.getString("code_hash"),
                row.getTimestamp("expires_at").toInstant(),
                row.getInt("failures"),
                row.getObject("subject_id", UUID.class),
                instant(row.getTimestamp("confirmed_at")),
                VerificationPurpose.valueOf(row.getString("purpose"))))
        .optional();
  }

  @Override
  public void failed(UUID verificationId) {
    jdbc.sql(
            "update phone_verification set failures = failures + 1, updated_at = now() where"
                + " verification_id = :id")
        .param("id", verificationId)
        .update();
  }

  @Override
  public void confirmed(UUID verificationId, @Nullable UUID subjectId, Instant at) {
    jdbc.sql(
            "update phone_verification set subject_id = :subject, confirmed_at = :at, code_cipher"
                + " = null, updated_at = now() where verification_id = :id")
        .param("subject", subjectId)
        .param("at", Columns.timestamp(at))
        .param("id", verificationId)
        .update();
  }

  private static @Nullable Instant instant(@Nullable Timestamp time) {
    return time == null ? null : time.toInstant();
  }

  @Override
  public void forgetBefore(Instant time) {
    jdbc.sql("delete from phone_verification where created_at < :before")
        .param("before", Columns.timestamp(time))
        .update();
    // The answers of the steps that a verification took end with it.
    jdbc.sql("delete from step_request where created_at < :before")
        .param("before", Columns.timestamp(time))
        .update();
  }
}

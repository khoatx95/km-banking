package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.model.PendingCode;
import com.kbi.identity.application.port.out.CodeQueue;
import com.kbi.identity.domain.VerificationPurpose;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The unsent codes, claimed so that only one instance sends each at a time. */
public class JdbcCodeQueue implements CodeQueue {
  /** How long a claim keeps others away. */
  private static final Duration CLAIM = Duration.ofSeconds(15);

  private final JdbcClient jdbc;
  private final ColumnCipher cipher;

  /** Creates the queue from its collaborators. */
  public JdbcCodeQueue(JdbcClient jdbc, ColumnCipher cipher) {
    this.jdbc = jdbc;
    this.cipher = cipher;
  }

  @Override
  public List<PendingCode> claim(Instant now, int limit) {
    return jdbc.sql(
            "update phone_verification set claimed_until = :claimed, updated_at = now() where"
                + " verification_id in (select verification_id from phone_verification where"
                + " code_cipher is not null and expires_at > :now and (claimed_until is null or"
                + " claimed_until <= :now) order by created_at limit :limit for update skip locked)"
                + " returning verification_id, phone_cipher, code_cipher, purpose")
        .param("claimed", Columns.timestamp(now.plus(CLAIM)))
        .param("now", Columns.timestamp(now))
        .param("limit", limit)
        .query((row, number) -> {
          UUID id = row.getObject("verification_id", UUID.class);
          return new PendingCode(
              id,
              cipher.decrypt(row.getString("phone_cipher"), id),
              cipher.decrypt(row.getString("code_cipher"), id),
              VerificationPurpose.valueOf(row.getString("purpose")));
        })
        .list();
  }

  @Override
  public void sent(UUID verificationId) {
    jdbc.sql(
            "update phone_verification set code_cipher = null, sent_at = now(), updated_at = now()"
                + " where verification_id = :id")
        .param("id", verificationId)
        .update();
  }
}

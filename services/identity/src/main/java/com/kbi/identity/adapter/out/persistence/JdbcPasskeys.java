package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.port.out.Passkeys;
import com.kbi.identity.domain.Passkey;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Passkeys in PostgreSQL. */
public class JdbcPasskeys implements Passkeys {
  private final JdbcClient jdbc;

  /** Creates the passkeys from their collaborators. */
  public JdbcPasskeys(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean store(UUID applicationId, Passkey passkey) {
    return jdbc.sql(
                "insert into credential (application_id, credential_id, public_key, sign_count,"
                    + " state) values (:application, :credential, :key, :count, 'INACTIVE') on"
                    + " conflict (application_id) do update set credential_id ="
                    + " excluded.credential_id, public_key = excluded.public_key, sign_count ="
                    + " excluded.sign_count, updated_at = now() where credential.state ="
                    + " 'INACTIVE'")
            .param("application", applicationId)
            .param("credential", passkey.credentialId())
            .param("key", passkey.publicKey())
            .param("count", passkey.signCount())
            .update()
        == 1;
  }

  @Override
  public boolean activate(UUID applicationId) {
    return jdbc.sql(
                "update credential set state = 'ACTIVE', updated_at = now() where application_id ="
                    + " :application and state = 'INACTIVE'")
            .param("application", applicationId)
            .update()
        == 1;
  }

  @Override
  public Optional<Passkey> active(UUID applicationId) {
    return jdbc.sql(
            "select credential_id, public_key, sign_count from credential where application_id ="
                + " :application and state = 'ACTIVE'")
        .param("application", applicationId)
        .query((row, number) ->
            new Passkey(
                row.getString("credential_id"),
                row.getString("public_key"),
                row.getLong("sign_count")))
        .optional();
  }

  @Override
  public boolean counted(UUID applicationId, Passkey checked, long counter) {
    return jdbc.sql(
                "update credential set sign_count = :counter, updated_at = now() where"
                    + " application_id = :application and state = 'ACTIVE' and credential_id ="
                    + " :credential and sign_count = :before")
            .param("counter", counter)
            .param("application", applicationId)
            .param("credential", checked.credentialId())
            .param("before", checked.signCount())
            .update()
        == 1;
  }

  @Override
  public void disable(UUID applicationId) {
    jdbc.sql(
            "update credential set state = 'DISABLED', updated_at = now() where application_id ="
                + " :application")
        .param("application", applicationId)
        .update();
  }
}

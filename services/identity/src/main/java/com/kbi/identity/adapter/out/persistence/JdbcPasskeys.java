package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.port.out.Passkeys;
import com.kbi.identity.domain.Passkey;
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
  public void disable(UUID applicationId) {
    jdbc.sql(
            "update credential set state = 'DISABLED', updated_at = now() where application_id ="
                + " :application")
        .param("application", applicationId)
        .update();
  }
}

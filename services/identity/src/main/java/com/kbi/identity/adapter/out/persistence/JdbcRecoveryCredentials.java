package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.model.NewCredential;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.RecoveryCredentials;
import com.kbi.identity.domain.Passkey;
import com.kbi.identity.domain.Recovery;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The new credentials of open recoveries and the replaced ones. */
public class JdbcRecoveryCredentials implements RecoveryCredentials {
  private final OneTimeSecrets secrets;
  private final JdbcClient jdbc;

  /** Creates it from its collaborators. */
  public JdbcRecoveryCredentials(JdbcClient jdbc, OneTimeSecrets secrets) {
    this.jdbc = jdbc;
    this.secrets = secrets;
  }

  @Override
  public void add(UUID recoveryId, String deviceKey) {
    jdbc.sql("insert into recovery_credential (recovery_id, device_key) values (:id, :key)")
        .param("id", recoveryId)
        .param("key", deviceKey)
        .update();
  }

  @Override
  public Optional<NewCredential> find(UUID recoveryId) {
    return jdbc.sql(
            "select device_key, credential_id, public_key, sign_count from recovery_credential"
                + " where recovery_id = :id")
        .param("id", recoveryId)
        .query((row, number) -> {
          String credential = row.getString("credential_id");
          return new NewCredential(
              row.getString("device_key"),
              credential == null
                  ? null
                  : new Passkey(
                      credential, row.getString("public_key"), row.getLong("sign_count")));
        })
        .optional();
  }

  @Override
  public void storePasskey(UUID recoveryId, Passkey passkey) {
    jdbc.sql(
            "update recovery_credential set credential_id = :credential, public_key = :key,"
                + " sign_count = :count, updated_at = now() where recovery_id = :id")
        .param("credential", passkey.credentialId())
        .param("key", passkey.publicKey())
        .param("count", passkey.signCount())
        .param("id", recoveryId)
        .update();
  }

  @Override
  public void forget(UUID recoveryId) {
    jdbc.sql("delete from recovery_credential where recovery_id = :id")
        .param("id", recoveryId)
        .update();
  }

  @Override
  public boolean taken(String deviceKeyOrCredentialId) {
    return jdbc.sql(
            "select exists (select 1 from device_binding where device_key = :value) or exists"
                + " (select 1 from credential where credential_id = :value) or exists (select 1"
                + " from revoked_credential where value_hash = :hash)")
        .param("value", deviceKeyOrCredentialId)
        .param("hash", hash(deviceKeyOrCredentialId))
        .query(Boolean.class)
        .single();
  }

  @Override
  public boolean revoked(String deviceKeyOrCredentialId) {
    return jdbc.sql("select exists (select 1 from revoked_credential where value_hash = :hash)")
        .param("hash", hash(deviceKeyOrCredentialId))
        .query(Boolean.class)
        .single();
  }

  @Override
  public void revoke(String deviceKeyOrCredentialId, Recovery recovery, Instant at) {
    jdbc.sql(
            "insert into revoked_credential (value_hash, application_id, recovery_id,"
                + " revoked_at) values (:hash, :application, :recovery, :at) on conflict"
                + " (value_hash) do nothing")
        .param("hash", hash(deviceKeyOrCredentialId))
        .param("application", recovery.applicationId())
        .param("recovery", recovery.id())
        .param("at", Columns.timestamp(at))
        .update();
  }

  @Override
  public void replace(UUID applicationId, String deviceKey, Passkey passkey) {
    // One row for each application: the earlier set is gone with the same statements.
    jdbc.sql(
            "update device_binding set device_key = :key, disabled = false, updated_at = now()"
                + " where application_id = :application")
        .param("key", deviceKey)
        .param("application", applicationId)
        .update();
    jdbc.sql(
            "insert into credential (application_id, credential_id, public_key, sign_count,"
                + " state) values (:application, :credential, :key, :count, 'ACTIVE') on conflict"
                + " (application_id) do update set credential_id = excluded.credential_id,"
                + " public_key = excluded.public_key, sign_count = excluded.sign_count, state ="
                + " 'ACTIVE', updated_at = now()")
        .param("application", applicationId)
        .param("credential", passkey.credentialId())
        .param("key", passkey.publicKey())
        .param("count", passkey.signCount())
        .update();
  }

  private String hash(String value) {
    return secrets.hash("revoked:" + value);
  }
}

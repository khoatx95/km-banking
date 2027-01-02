package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.port.out.Subjects;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Customers by the keyed hash of their number. */
public class JdbcSubjects implements Subjects {
  private final JdbcClient jdbc;
  private final ColumnCipher cipher;

  /** Creates the subjects from their collaborators. */
  public JdbcSubjects(JdbcClient jdbc, ColumnCipher cipher) {
    this.jdbc = jdbc;
    this.cipher = cipher;
  }

  @Override
  public UUID subjectOfVerification(UUID verificationId) {
    var source =
        jdbc.sql(
                "select number_hash, phone_cipher from phone_verification where verification_id ="
                    + " :id")
            .param("id", verificationId)
            .query((row, number) ->
                Map.entry(row.getString("number_hash"), row.getString("phone_cipher")))
            .single();
    UUID fresh = UUID.randomUUID();
    String phone = cipher.decrypt(source.getValue(), verificationId);
    jdbc.sql(
            "insert into subject (subject_id, number_hash, phone_cipher) values (:id, :hash,"
                + " :phone) on conflict (number_hash) do nothing")
        .param("id", fresh)
        .param("hash", source.getKey())
        .param("phone", cipher.encrypt(phone, fresh))
        .update();
    return jdbc.sql("select subject_id from subject where number_hash = :hash")
        .param("hash", source.getKey())
        .query((row, number) -> row.getObject("subject_id", UUID.class))
        .single();
  }

  @Override
  public Optional<UUID> knownSubjectOfVerification(UUID verificationId) {
    return jdbc.sql(
            "select s.subject_id from phone_verification v join subject s on s.number_hash ="
                + " v.number_hash where v.verification_id = :id")
        .param("id", verificationId)
        .query((row, number) -> row.getObject("subject_id", UUID.class))
        .optional();
  }

  @Override
  public Optional<UUID> byNumber(String numberHash) {
    return jdbc.sql("select subject_id from subject where number_hash = :hash")
        .param("hash", numberHash)
        .query((row, number) -> row.getObject("subject_id", UUID.class))
        .optional();
  }

  @Override
  public void lock(UUID subjectId) {
    jdbc.sql("select subject_id from subject where subject_id = :id for update")
        .param("id", subjectId)
        .query((row, number) -> row.getObject("subject_id", UUID.class))
        .optional();
  }

  @Override
  public Optional<String> phoneNumber(UUID subjectId) {
    return jdbc.sql("select phone_cipher from subject where subject_id = :id")
        .param("id", subjectId)
        .query(String.class)
        .optional()
        .map(stored -> cipher.decrypt(stored, subjectId));
  }
}

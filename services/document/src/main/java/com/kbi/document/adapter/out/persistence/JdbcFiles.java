package com.kbi.document.adapter.out.persistence;

import com.kbi.document.application.model.StoredObject;
import com.kbi.document.application.port.out.Files;
import com.kbi.document.domain.FileKind;
import com.kbi.document.domain.MediaType;
import com.kbi.document.domain.StoredFile;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The records of the files in PostgreSQL. */
public class JdbcFiles implements Files {
  private static final String SELECT =
      "select file_id, application_id, file_kind, media_type, content_digest, size_bytes,"
          + " uploaded_at, recovery_id from stored_file";

  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcFiles(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(StoredFile file) {
    jdbc.sql(
            "insert into stored_file (file_id, application_id, file_kind, media_type,"
                + " content_digest, size_bytes, uploaded_at, recovery_id) values (:file,"
                + " :application, :kind, :type, :digest, :size, :uploaded,"
                + " cast(:recovery as uuid)) on conflict (file_id) do nothing")
        .param("file", file.fileId())
        .param("application", file.applicationId())
        .param("kind", file.kind().name())
        .param("type", file.mediaType().name())
        .param("digest", file.digest())
        .param("size", file.size())
        .param("uploaded", Columns.timestamp(file.uploadedAt()))
        .param("recovery", file.recoveryId())
        .update();
  }

  @Override
  public Optional<StoredFile> find(UUID fileId) {
    return jdbc.sql(SELECT + " where file_id = :file")
        .param("file", fileId)
        .query((row, number) -> file(row))
        .optional();
  }

  @Override
  public boolean stored(UUID fileId) {
    return objectKey(fileId).isPresent();
  }

  @Override
  public Optional<String> objectKey(UUID fileId) {
    return jdbc.sql(
            "select object_key from stored_file where file_id = :file and object_key is not null")
        .param("file", fileId)
        .query((row, number) -> Objects.requireNonNull(row.getString("object_key")))
        .optional();
  }

  @Override
  public boolean markStored(UUID fileId, StoredObject object) {
    boolean first =
        jdbc.sql(
                    "update stored_file set object_key = :key, object_digest = :digest, updated_at"
                        + " = now() where file_id = :file and object_key is null")
                .param("file", fileId)
                .param("key", object.key())
                .param("digest", object.digest())
                .update()
            == 1;
    if (!first) {
      jdbc.sql("insert into pending_deletion (object_key) values (:key)")
          .param("key", object.key())
          .update();
    }
    return first;
  }

  @Override
  public List<StoredFile> of(UUID applicationId) {
    return jdbc.sql(
            SELECT
                + " where application_id = :application and recovery_id is null"
                + " and object_key is not null order by uploaded_at desc, file_id")
        .param("application", applicationId)
        .query((row, number) -> file(row))
        .list();
  }

  @Override
  public List<StoredFile> ofRecovery(UUID recoveryId) {
    return jdbc.sql(
            SELECT
                + " where recovery_id = :recovery and object_key is not null"
                + " order by uploaded_at desc, file_id")
        .param("recovery", recoveryId)
        .query((row, number) -> file(row))
        .list();
  }

  private static StoredFile file(ResultSet row) throws SQLException {
    return new StoredFile(
        row.getObject("file_id", UUID.class),
        row.getObject("application_id", UUID.class),
        FileKind.valueOf(row.getString("file_kind")),
        MediaType.valueOf(row.getString("media_type")),
        row.getString("content_digest"),
        row.getLong("size_bytes"),
        row.getObject("uploaded_at", OffsetDateTime.class).toInstant(),
        row.getObject("recovery_id", UUID.class));
  }
}

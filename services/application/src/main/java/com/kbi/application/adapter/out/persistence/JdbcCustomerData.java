package com.kbi.application.adapter.out.persistence;

import com.kbi.application.application.model.DataVersion;
import com.kbi.application.application.port.out.CustomerDataRepository;
import com.kbi.application.domain.CustomerData;
import com.kbi.application.domain.DataSource;
import com.kbi.application.domain.Field;
import com.kbi.application.domain.FieldValue;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Versions of customer data; all values of a version are one encrypted column. */
public class JdbcCustomerData implements CustomerDataRepository {
  private static final String SELECT =
      "select application_id, version_number, data_source, payload, recorded_at, created_by"
          + " from customer_data_version where application_id = :application";

  private final JdbcClient jdbc;
  private final FieldCipher cipher;
  private final JsonMapper json;

  /** Creates the jdbc customer data from its collaborators. */
  public JdbcCustomerData(JdbcClient jdbc, FieldCipher cipher, JsonMapper json) {
    this.jdbc = jdbc;
    this.cipher = cipher;
    this.json = json;
  }

  @Override
  public Optional<DataVersion> latest(UUID applicationId) {
    return jdbc.sql(SELECT + " order by version_number desc limit 1")
        .param("application", applicationId)
        .query((row, number) -> version(row))
        .optional();
  }

  @Override
  public Optional<DataVersion> find(UUID applicationId, int version) {
    return jdbc.sql(SELECT + " and version_number = :version")
        .param("application", applicationId)
        .param("version", version)
        .query((row, number) -> version(row))
        .optional();
  }

  @Override
  public List<DataVersion> after(UUID applicationId, int version, int limit) {
    return jdbc.sql(SELECT + " and version_number > :version order by version_number limit :limit")
        .param("application", applicationId)
        .param("version", version)
        .param("limit", limit)
        .query((row, number) -> version(row))
        .list();
  }

  @Override
  public void add(DataVersion version) {
    Map<String, Map<String, String>> values = new LinkedHashMap<>();
    version
        .data()
        .fields()
        .forEach((field, value) ->
            values.put(
                field.key(), Map.of("value", value.value(), "source", value.source().name())));
    jdbc.sql(
            "insert into customer_data_version (application_id, version_number, data_source,"
                + " payload, recorded_at, created_at, updated_at, created_by, updated_by) values"
                + " (:application, :version, :source, :payload, :at, :at, :at, :by, :by)")
        .param("application", version.applicationId())
        .param("version", version.version())
        .param("source", version.source().name())
        .param(
            "payload",
            cipher.encrypt(
                json.writeValueAsString(values), row(version.applicationId(), version.version())))
        .param("at", Columns.timestamp(version.recordedAt()))
        .param("by", version.recordedBy())
        .update();
  }

  private DataVersion version(ResultSet row) throws SQLException {
    UUID application = Objects.requireNonNull(row.getObject("application_id", UUID.class));
    int version = row.getInt("version_number");
    JsonNode stored =
        json.readTree(cipher.decrypt(row.getBytes("payload"), row(application, version)));
    EnumMap<Field, FieldValue> fields = new EnumMap<>(Field.class);
    stored
        .propertyStream()
        .forEach(entry ->
            fields.put(
                Field.ofKey(entry.getKey()),
                new FieldValue(
                    entry.getValue().get("value").asString(),
                    DataSource.valueOf(entry.getValue().get("source").asString()))));
    return new DataVersion(
        application,
        version,
        DataSource.valueOf(row.getString("data_source")),
        new CustomerData(fields),
        Columns.instant(row.getTimestamp("recorded_at")),
        row.getString("created_by"));
  }

  /** What a ciphertext is bound to, so that it cannot be moved to another row. */
  private static String row(UUID application, int version) {
    return application + "/" + version;
  }
}

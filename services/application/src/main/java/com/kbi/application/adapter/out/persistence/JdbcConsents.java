package com.kbi.application.adapter.out.persistence;

import com.kbi.application.application.port.out.ConsentRepository;
import com.kbi.application.domain.Consent;
import com.kbi.application.domain.ConsentPurpose;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Consents in PostgreSQL. */
public class JdbcConsents implements ConsentRepository {
  private static final String SELECT =
      "select consent_id, application_id, purpose, text_version, recovery_id, recorded_at,"
          + " created_by"
          + " from consent where application_id = :application";
  private static final String ORDER = " order by recorded_at, consent_id limit :limit";
  // The list holds the consents of onboarding; one to a recovery has no place in its contract.
  private static final String LISTED = SELECT + " and recovery_id is null";
  private static final String FIRST_PAGE = LISTED + ORDER;
  private static final String NEXT_PAGE =
      LISTED
          + " and (recorded_at, consent_id) > (select recorded_at, consent_id from consent"
          + " where application_id = :application and consent_id = :after)"
          + ORDER;

  private final JdbcClient jdbc;

  /** Creates the jdbc consents from its collaborators. */
  public JdbcConsents(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Consent> find(
      UUID applicationId, ConsentPurpose purpose, String textVersion, @Nullable UUID recoveryId) {
    return jdbc.sql(
            SELECT
                + " and purpose = :purpose and text_version = :version and recovery_id is not"
                + " distinct from cast(:recovery as uuid)")
        .param("application", applicationId)
        .param("purpose", purpose.name())
        .param("version", textVersion)
        .param("recovery", recoveryId)
        .query((row, number) -> consent(row))
        .optional();
  }

  @Override
  public Optional<Consent> find(UUID applicationId, UUID consentId) {
    return jdbc.sql(SELECT + " and consent_id = :consent")
        .param("application", applicationId)
        .param("consent", consentId)
        .query((row, number) -> consent(row))
        .optional();
  }

  @Override
  public boolean consented(UUID applicationId, ConsentPurpose purpose) {
    return jdbc.sql(
            "select exists (select 1 from consent where application_id = :application"
                + " and purpose = :purpose)")
        .param("application", applicationId)
        .param("purpose", purpose.name())
        .query(Boolean.class)
        .single();
  }

  @Override
  public void add(Consent consent) {
    jdbc.sql(
            "insert into consent (consent_id, application_id, purpose, text_version, recovery_id,"
                + " recorded_at, created_at, updated_at, created_by, updated_by) values (:id,"
                + " :application, :purpose, :version, :recovery, :at, :at, :at, :by, :by)")
        .param("recovery", consent.recoveryId())
        .param("id", consent.id())
        .param("application", consent.applicationId())
        .param("purpose", consent.purpose().name())
        .param("version", consent.textVersion())
        .param("at", Columns.timestamp(consent.recordedAt()))
        .param("by", consent.recordedBy())
        .update();
  }

  @Override
  public List<Consent> page(UUID applicationId, @Nullable UUID after, int limit) {
    var query =
        jdbc.sql(after == null ? FIRST_PAGE : NEXT_PAGE)
            .param("application", applicationId)
            .param("limit", limit);
    return (after == null ? query : query.param("after", after))
        .query((row, number) -> consent(row))
        .list();
  }

  private static Consent consent(ResultSet row) throws SQLException {
    return new Consent(
        Objects.requireNonNull(row.getObject("consent_id", UUID.class)),
        Objects.requireNonNull(row.getObject("application_id", UUID.class)),
        ConsentPurpose.valueOf(row.getString("purpose")),
        row.getString("text_version"),
        row.getObject("recovery_id", UUID.class),
        Columns.instant(row.getTimestamp("recorded_at")),
        row.getString("created_by"));
  }
}

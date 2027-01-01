package com.kbi.audit.adapter.out.persistence;

import com.kbi.audit.application.model.HoldPosition;
import com.kbi.audit.application.port.out.LegalHoldRepository;
import com.kbi.audit.domain.HoldChange;
import com.kbi.audit.domain.HoldReason;
import com.kbi.audit.domain.HoldStatus;
import com.kbi.audit.domain.HoldTerms;
import com.kbi.audit.domain.LegalHoldRequest;
import com.kbi.audit.domain.Signoff;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Legal hold requests. */
public class JdbcLegalHolds implements LegalHoldRepository {
  private static final String SELECT =
      "select request_id, application_id, hold_change, reason_code, case_reference, requested_by,"
          + " requested_at, confirmed_by, confirmed_at from legal_hold_request";

  private static final String WAITING =
      "select request_id, application_id, hold_change, reason_code, case_reference, requested_by,"
          + " requested_at, confirmed_by, confirmed_at from legal_hold_request"
          + " where confirmed_at is null and (requested_at, request_id) > (:at, :id)"
          + " order by requested_at, request_id limit :limit";

  private static final String APPLYING =
      "select request_id, application_id, hold_change, reason_code, case_reference, requested_by,"
          + " requested_at, confirmed_by, confirmed_at from legal_hold_request r"
          + " where confirmed_at is not null and (requested_at, request_id) > (:at, :id)"
          + " and (select count(*) from legal_hold_service s where s.request_id = r.request_id"
          + " and s.service in (:holders)) < :all"
          + " order by requested_at, request_id limit :limit";

  private static final String IN_EFFECT =
      "select request_id, application_id, hold_change, reason_code, case_reference, requested_by,"
          + " requested_at, confirmed_by, confirmed_at from legal_hold_request r"
          + " where confirmed_at is not null and (requested_at, request_id) > (:at, :id)"
          + " and (select count(*) from legal_hold_service s where s.request_id = r.request_id"
          + " and s.service in (:holders)) >= :all"
          + " order by requested_at, request_id limit :limit";

  private final JdbcClient jdbc;

  /** Creates the jdbc legal holds from its collaborators. */
  public JdbcLegalHolds(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<LegalHoldRequest> find(UUID id) {
    return jdbc.sql(SELECT + " where request_id = :id")
        .param("id", id)
        .query((row, number) -> request(row))
        .optional();
  }

  @Override
  public Optional<LegalHoldRequest> pending(UUID applicationId, HoldChange change) {
    return jdbc.sql(
            SELECT
                + " where application_id = :application and hold_change = :change"
                + " and confirmed_at is null")
        .param("application", applicationId)
        .param("change", change.name())
        .query((row, number) -> request(row))
        .optional();
  }

  @Override
  public List<LegalHoldRequest> list(
      HoldStatus status, Set<String> holders, @Nullable HoldPosition after, int limit) {
    // A position before every request starts the first page.
    Instant since = after == null ? Instant.EPOCH : after.requestedAt();
    UUID previous = after == null ? new UUID(0, 0) : after.requestId();
    String listed =
        switch (status) {
          case PENDING_CONFIRMATION -> WAITING;
          case PENDING_SERVICES -> APPLYING;
          case IN_EFFECT -> IN_EFFECT;
        };
    return jdbc.sql(listed)
        .param("at", Columns.timestamp(since))
        .param("id", previous)
        // An empty list makes no SQL: a name no service has stands for "no holders".
        .param("holders", holders.isEmpty() ? Set.of("") : holders)
        .param("all", holders.size())
        .param("limit", limit)
        .query((row, number) -> request(row))
        .list();
  }

  @Override
  public void insert(LegalHoldRequest request) {
    try {
      jdbc.sql(
              "insert into legal_hold_request (request_id, application_id, hold_change,"
                  + " reason_code, case_reference, requested_by, requested_at, created_at,"
                  + " updated_at, created_by, updated_by) values (:id, :application, :change,"
                  + " :reason, :reference, :person, :at, :at, :at, :person, :person)")
          .param("id", request.id())
          .param("application", request.applicationId())
          .param("change", request.terms().change().name())
          .param("reason", request.terms().reason().name())
          .param("reference", request.terms().caseReference())
          .param("person", request.requested().person())
          .param("at", Columns.timestamp(request.requested().at()))
          .update();
    } catch (DuplicateKeyException raced) {
      throw new com.kbi.audit.domain.HoldConflictException(
          "another request for this application is waiting", raced);
    }
  }

  @Override
  public void confirm(LegalHoldRequest request) {
    Signoff second = java.util.Objects.requireNonNull(request.confirmed(), "confirmed");
    int updated =
        jdbc.sql(
                "update legal_hold_request set confirmed_by = :person, confirmed_at = :at,"
                    + " updated_by = :person, updated_at = :at"
                    + " where request_id = :id and confirmed_at is null")
            .param("person", second.person())
            .param("at", Columns.timestamp(second.at()))
            .param("id", request.id())
            .update();
    if (updated != 1) {
      throw new com.kbi.audit.domain.HoldConflictException("the request is already confirmed");
    }
  }

  @Override
  public void applied(UUID requestId, String service) {
    jdbc.sql(
            "insert into legal_hold_service (request_id, service) values (:id, :service)"
                + " on conflict do nothing")
        .param("id", requestId)
        .param("service", service)
        .update();
  }

  @Override
  public Set<String> appliedBy(UUID requestId) {
    return jdbc
        .sql(
            "select service from legal_hold_service where request_id = :id order by service"
                + " limit 100")
        .param("id", requestId)
        .query(String.class)
        .list()
        .stream()
        .collect(Collectors.toUnmodifiableSet());
  }

  private static LegalHoldRequest request(ResultSet row) throws SQLException {
    String second = row.getString("confirmed_by");
    Instant secondAt = Columns.optionalInstant(row, "confirmed_at");
    return new LegalHoldRequest(
        row.getObject("request_id", UUID.class),
        row.getObject("application_id", UUID.class),
        new HoldTerms(
            HoldChange.valueOf(Columns.text(row, "hold_change")),
            HoldReason.valueOf(Columns.text(row, "reason_code")),
            Columns.text(row, "case_reference")),
        new Signoff(Columns.text(row, "requested_by"), Columns.instant(row, "requested_at")),
        second == null || secondAt == null ? null : new Signoff(second, secondAt));
  }
}

package com.kbi.console.adapter.in.web;

import com.kbi.console.application.model.AuditQuery;
import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * The fields of the search, as they were typed; times are in UTC. An empty field does not restrict.
 */
public record AuditSearchForm(
    String applicationId, String actor, String action, String from, String to) {
  /** Takes a missing field as an empty one. */
  public AuditSearchForm {
    applicationId = applicationId == null ? "" : applicationId.strip();
    actor = actor == null ? "" : actor.strip();
    action = action == null ? "" : action.strip();
    from = from == null ? "" : from.strip();
    to = to == null ? "" : to.strip();
  }

  AuditQuery query() {
    return new AuditQuery(
        read(applicationId, UUID::fromString),
        read(actor, Function.identity()),
        read(action, Function.identity()),
        read(from, text -> LocalDateTime.parse(text).toInstant(ZoneOffset.UTC)),
        read(to, text -> LocalDateTime.parse(text).toInstant(ZoneOffset.UTC)));
  }

  private static <T> @Nullable T read(String text, Function<String, T> parser) {
    if (text.isEmpty()) {
      return null;
    }
    try {
      return parser.apply(text);
    } catch (IllegalArgumentException | DateTimeParseException unreadable) {
      throw new RefusedException(Refusal.INVALID, unreadable);
    }
  }
}

package com.kbi.console.adapter.out.client;

import com.kbi.console.application.model.AuditEntry;
import com.kbi.console.application.model.AuditQuery;
import com.kbi.console.application.model.Hold;
import com.kbi.console.application.model.HoldRequest;
import com.kbi.console.application.model.Page;
import com.kbi.console.application.port.out.AuditLog;
import com.kbi.console.application.port.out.LegalHolds;
import com.kbi.console.domain.HoldStatus;
import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The audit service over its API. */
public class AuditClient implements AuditLog, LegalHolds {
  private static final String HOLDS = "/v1/legal-holds";

  private final ServiceCalls audit;

  /** Creates the client. */
  public AuditClient(ServiceCalls audit) {
    this.audit = audit;
  }

  @Override
  public Page<AuditEntry> search(String token, AuditQuery query, @Nullable String cursor) {
    Map<String, String> asked = new LinkedHashMap<>();
    put(asked, "applicationId", query.applicationId());
    put(asked, "actor", query.actor());
    put(asked, "action", query.action());
    put(asked, "from", query.from());
    put(asked, "to", query.to());
    put(asked, "cursor", cursor);
    String text = asked.isEmpty() ? "" : "?" + Calls.encoded(asked);
    try {
      Entries entries = audit.get(token, "/v1/audit-entries" + text, Entries.class);
      return new Page<>(entries.items(), entries.nextCursor());
    } catch (RefusedException refused) {
      // audit answers 404 while its search is switched off.
      if (refused.refusal() == Refusal.UNKNOWN) {
        throw new RefusedException(Refusal.UNAVAILABLE, refused);
      }
      throw refused;
    }
  }

  @Override
  public Page<Hold> list(String token, HoldStatus status, @Nullable String cursor) {
    Map<String, String> asked = new LinkedHashMap<>();
    asked.put("status", status.name());
    put(asked, "cursor", cursor);
    Holds holds = audit.get(token, HOLDS + "?" + Calls.encoded(asked), Holds.class);
    return new Page<>(holds.items(), holds.nextCursor());
  }

  @Override
  public void request(String token, HoldRequest request) {
    audit.post(token, HOLDS, request);
  }

  @Override
  public void confirm(String token, UUID requestId) {
    try {
      audit.post(token, HOLDS + "/" + requestId + "/confirmations", null);
    } catch (RefusedException refused) {
      // Only a compliance person gets here, whom audit refuses for the own request.
      if (refused.refusal() == Refusal.FORBIDDEN) {
        throw new RefusedException(Refusal.SECOND_PERSON, refused);
      }
      throw refused;
    }
  }

  private static void put(Map<String, String> query, String name, @Nullable Object value) {
    if (value != null) {
      query.put(name, value.toString());
    }
  }

  /** A page of entries as audit sends it. */
  record Entries(List<AuditEntry> items, @Nullable String nextCursor) {}

  /** A page of hold requests as audit sends it. */
  record Holds(List<Hold> items, @Nullable String nextCursor) {}
}

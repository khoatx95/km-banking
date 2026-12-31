package com.kbi.console.adapter.out.client;

import com.kbi.console.application.model.Page;
import com.kbi.console.application.model.PendingImport;
import com.kbi.console.application.port.out.Blocklists;
import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The blocklist operations of screening over its API. */
public class ScreeningClient implements Blocklists {
  private static final String IMPORTS = "/v1/blocklist-imports";

  private final ServiceCalls lists;
  private final ServiceCalls files;

  /**
   * Creates the client.
   *
   * @param lists the calls that read
   * @param files the calls that carry a whole list, with their longer time limit
   */
  public ScreeningClient(ServiceCalls lists, ServiceCalls files) {
    this.lists = lists;
    this.files = files;
  }

  @Override
  public Page<PendingImport> waiting(String token, @Nullable String cursor) {
    Map<String, String> asked = new LinkedHashMap<>();
    asked.put("status", "PENDING");
    if (cursor != null) {
      asked.put("cursor", cursor);
    }
    Waiting waiting = lists.get(token, IMPORTS + "?" + Calls.encoded(asked), Waiting.class);
    return new Page<>(waiting.items(), waiting.nextCursor());
  }

  @Override
  public void propose(String token, UUID importId, List<String> numbers) {
    files.put(token, IMPORTS + "/" + importId, new Blocklist(numbers));
  }

  @Override
  public void approve(String token, UUID importId, List<String> copy) {
    try {
      files.post(token, IMPORTS + "/" + importId + "/approval", new Blocklist(copy));
    } catch (RefusedException refused) {
      if (refused.refusal() == Refusal.FORBIDDEN) {
        throw new RefusedException(Refusal.SECOND_PERSON, refused);
      }
      if (refused.refusal() == Refusal.CONFLICT) {
        throw new RefusedException(Refusal.COPY_REFUSED, refused);
      }
      throw refused;
    }
  }

  /** The waiting proposals as screening sends them. */
  record Waiting(List<PendingImport> items, @Nullable String nextCursor) {}

  /** A list as screening takes it. */
  record Blocklist(List<String> identityNumbers) {
    /** Never prints a number. */
    @Override
    public String toString() {
      return "Blocklist[" + identityNumbers.size() + " numbers]";
    }
  }
}

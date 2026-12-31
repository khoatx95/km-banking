package com.kbi.console.adapter.out.client;

import com.kbi.console.application.model.Page;
import com.kbi.console.application.model.Stopped;
import com.kbi.console.application.port.out.Recoveries;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The operations of onboarding for operators. */
public class OnboardingClient implements Recoveries {
  private static final String APPLICATIONS = "/v1/applications";

  private final ServiceCalls onboarding;

  /** Creates the client. */
  public OnboardingClient(ServiceCalls onboarding) {
    this.onboarding = onboarding;
  }

  @Override
  public Page<Stopped> stopped(String token, @Nullable String cursor) {
    Map<String, String> query = new LinkedHashMap<>();
    query.put("status", "MANUAL_RECOVERY");
    if (cursor != null) {
      query.put("cursor", cursor);
    }
    Waiting waiting =
        onboarding.get(token, APPLICATIONS + "?" + Calls.encoded(query), Waiting.class);
    return new Page<>(waiting.items(), waiting.nextCursor());
  }

  @Override
  public void retry(String token, UUID applicationId) {
    onboarding.post(token, APPLICATIONS + "/" + applicationId + "/retries", null);
  }

  @Override
  public void abandon(String token, UUID applicationId) {
    onboarding.post(token, APPLICATIONS + "/" + applicationId + "/abandonments", null);
  }

  /** The list as onboarding sends it. */
  record Waiting(List<Stopped> items, @Nullable String nextCursor) {}
}

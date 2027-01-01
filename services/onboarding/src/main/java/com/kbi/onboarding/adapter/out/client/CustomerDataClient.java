package com.kbi.onboarding.adapter.out.client;

import com.kbi.onboarding.application.port.out.CustomerDataGateway;
import com.kbi.onboarding.domain.Refusal;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/** The application service's consent and customer data API. */
public class CustomerDataClient implements CustomerDataGateway {
  private static final String APPLICATIONS = "/v1/applications/";
  private static final String KEY = "Idempotency-Key";

  private final ServiceClient client;
  private final JsonMapper json;

  /** Creates the client of the application service. */
  public CustomerDataClient(ServiceClient client, JsonMapper json) {
    this.client = client;
    this.json = json;
  }

  @Override
  public void consent(UUID applicationId, String purpose, String textVersion, String key) {
    client.call(
        "POST",
        APPLICATIONS + applicationId + "/consents",
        json.writeValueAsString(Map.of("purpose", purpose, "textVersion", textVersion)),
        Map.of(KEY, key),
        Map.of());
  }

  @Override
  public void customerData(UUID applicationId, Map<String, String> values, String key) {
    client.call(
        "POST",
        APPLICATIONS + applicationId + "/data-versions",
        json.writeValueAsString(Map.of("source", "CUSTOMER", "values", values)),
        Map.of(KEY, key),
        Map.of(400, Refusal.DATA_REFUSED, 409, Refusal.DATA_REFUSED));
  }
}

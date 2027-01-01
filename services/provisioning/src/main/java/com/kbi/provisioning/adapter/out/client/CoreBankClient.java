package com.kbi.provisioning.adapter.out.client;

import com.kbi.provisioning.application.model.BankCall;
import com.kbi.provisioning.application.port.out.CoreBank;
import com.kbi.provisioning.domain.Applicant;
import com.kbi.provisioning.domain.BankRecords;
import com.kbi.provisioning.domain.Refusal;
import com.kbi.provisioning.domain.RefusedException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The core banking operations of integration (SAD-002). A definite success is returned; a refusal
 * of the provider is {@code DECLINED} or {@code UNREADABLE}, and everything else, such as an
 * unknown outcome or no answer, {@code UNAVAILABLE}.
 */
public class CoreBankClient implements CoreBank {
  private final ServiceClient integration;
  private final JsonMapper json;
  private final String product;

  /** Creates the client; accounts are opened with the product. */
  public CoreBankClient(ServiceClient integration, JsonMapper json, String product) {
    this.integration = integration;
    this.json = json;
    this.product = product;
  }

  @Override
  public BankRecords lookUp(BankCall call) {
    JsonNode found = send("reference-searches", call, null);
    return new BankRecords(
        optional(found, "customerReference"), optional(found, "accountReference"));
  }

  @Override
  public @Nullable String findCustomer(BankCall call, String identityNumber) {
    var found = send("customer-searches", call, Map.of("identityNumber", identityNumber));
    return optional(found, "customerReference");
  }

  @Override
  public String createCustomer(BankCall call, Applicant applicant) {
    var data =
        Map.of(
            "fullName", applicant.fullName(),
            "dateOfBirth", applicant.dateOfBirth().toString(),
            "identityNumber", applicant.identityNumber(),
            "address", applicant.address());
    return required(send("customers", call, data), "customerReference");
  }

  @Override
  public String createAccount(BankCall call, String customer) {
    var data = Map.of("customerReference", customer, "product", product);
    return required(send("accounts", call, data), "accountReference");
  }

  @Override
  public void close(BankCall call, BankRecords records) {
    Map<String, String> data = new LinkedHashMap<>();
    String customer = records.customer();
    if (customer != null) {
      data.put("customerReference", customer);
    }
    String account = records.account();
    if (account != null) {
      data.put("accountReference", account);
    }
    send("closures", call, data);
  }

  /** Sends one operation and returns the records of its result. */
  private JsonNode send(String operation, BankCall call, @Nullable Map<String, String> data) {
    Map<String, Object> request = new LinkedHashMap<>();
    request.put("applicationId", call.applicationId().toString());
    request.put("reference", call.reference());
    if (data != null) {
      request.put("data", data);
    }
    String body =
        integration.call(
            "POST",
            "/v1/core-banking/" + operation,
            json.writeValueAsString(request),
            Map.of(),
            Map.of(422, Refusal.UNREADABLE));
    JsonNode answer = Answered.object(json, body);
    String outcome = Answered.text(answer, "outcome");
    if (outcome.equals("DECLINED")) {
      throw new RefusedException(Refusal.DECLINED);
    }
    if (!outcome.equals("SUCCEEDED")) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return answer.path("result");
  }

  private static @Nullable String optional(JsonNode records, String field) {
    String value = records.path(field).asString("");
    return value.isEmpty() ? null : value;
  }

  private static String required(JsonNode records, String field) {
    String value = optional(records, field);
    if (value == null) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return value;
  }
}

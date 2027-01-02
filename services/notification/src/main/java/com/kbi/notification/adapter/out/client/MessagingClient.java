package com.kbi.notification.adapter.out.client;

import com.kbi.notification.application.port.out.Gateway;
import com.kbi.notification.domain.Message;
import com.kbi.notification.domain.Refusal;
import com.kbi.notification.domain.RefusedException;
import com.kbi.notification.domain.SendResult;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** Calls the messaging operations of integration (PRD-002 FR-024). */
public class MessagingClient implements Gateway {
  private static final Map<Integer, Refusal> REFUSALS =
      Map.of(422, Refusal.UNKNOWN, 504, Refusal.OUTCOME_UNKNOWN);

  private final Channels channels;
  private final JsonMapper json;

  /**
   * The operations of integration, each behind its own breaker, so that one failing channel leaves
   * the others working.
   *
   * @param push the client of the push messages
   * @param sms the client of the SMS
   * @param email the client of the emails
   */
  public record Channels(ServiceClient push, ServiceClient sms, ServiceClient email) {}

  /** Creates the client from the operations. */
  public MessagingClient(Channels channels, JsonMapper json) {
    this.channels = channels;
    this.json = json;
  }

  @Override
  public SendResult push(Message message, String deviceToken) {
    return send(
        channels.push(),
        "/v1/push/messages",
        message,
        Map.of(
            "deviceToken", deviceToken,
            "title", message.kind().title(),
            "body", message.kind().body()));
  }

  @Override
  public SendResult sms(Message message, String phoneNumber) {
    return send(
        channels.sms(),
        "/v1/telco/sms",
        message,
        Map.of("phoneNumber", phoneNumber, "text", message.kind().body()));
  }

  @Override
  public SendResult email(Message message, String address) {
    return send(
        channels.email(),
        "/v1/email/messages",
        message,
        Map.of(
            "to", address,
            "subject", message.kind().title(),
            "body", message.kind().body()));
  }

  private SendResult send(
      ServiceClient integration, String path, Message message, Map<String, String> data) {
    try {
      String answer =
          integration.callOnce(
              path,
              message.id().toString(),
              reference ->
                  json.writeValueAsString(
                      Map.of(
                          "applicationId", message.applicationId(),
                          "reference", reference,
                          "data", data)),
              REFUSALS);
      return json.readTree(answer).path("outcome").asString("").equals("SUCCEEDED")
          ? SendResult.SENT
          : SendResult.REFUSED;
    } catch (RefusedException refused) {
      return switch (refused.refusal()) {
        case UNKNOWN -> SendResult.REFUSED;
        case OUTCOME_UNKNOWN -> SendResult.UNKNOWN_OUTCOME;
        case UNAVAILABLE -> SendResult.UNAVAILABLE;
      };
    }
  }
}

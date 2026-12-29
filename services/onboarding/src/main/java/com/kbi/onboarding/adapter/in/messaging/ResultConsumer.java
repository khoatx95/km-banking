package com.kbi.onboarding.adapter.in.messaging;

import com.kbi.onboarding.application.model.Answer;
import com.kbi.onboarding.application.port.in.ResultUseCase;
import com.kbi.onboarding.domain.Result;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.jspecify.annotations.Nullable;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** The results of the commands that onboarding sent. */
@Component
public class ResultConsumer {
  /** The result topics, one listener for all of them. */
  public static final List<String> RESULT_TOPICS =
      ResultRoutes.ALL.stream().map(ResultRoutes.Route::topic).toList();

  private final ResultUseCase results;
  private final Envelopes envelopes;

  /** Creates the result consumer from its collaborators. */
  public ResultConsumer(ResultUseCase results, EventContract contract) {
    this.results = results;
    this.envelopes = new Envelopes(contract);
  }

  /** The topics this listener reads. */
  public String[] topics() {
    return RESULT_TOPICS.toArray(String[]::new);
  }

  @KafkaListener(id = "results", idIsGroup = false, topics = "#{__listener.topics()}")
  void result(ConsumerRecord<String, String> received) {
    result(received.topic(), received.value());
  }

  void result(String topic, String message) {
    ResultRoutes.Route route =
        ResultRoutes.of(topic)
            .orElseThrow(() -> new InvalidEventException("no result is read from the topic"));
    JsonNode event = envelopes.read(route.schema(), topic, message);
    results.receive(Envelopes.delivery(event), answer(route, event.get("data")));
  }

  private static Answer answer(ResultRoutes.Route route, JsonNode data) {
    String outcome = route.outcome();
    Result result =
        new Result(
            route.step(),
            outcome == null ? data.get("outcome").asString() : outcome,
            id(data, route.reference()),
            data.has("termsDigest") ? data.get("termsDigest").asString() : null);
    List<String> reasons = new ArrayList<>();
    data.path("reasonCodes").forEach(code -> reasons.add(code.asString()));
    return new Answer(UUID.fromString(data.get("commandId").asString()), result, reasons);
  }

  private static @Nullable UUID id(JsonNode data, @Nullable String field) {
    return field == null ? null : UUID.fromString(data.get(field).asString());
  }
}

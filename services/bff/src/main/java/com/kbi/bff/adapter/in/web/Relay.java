package com.kbi.bff.adapter.in.web;

import com.kbi.bff.application.model.Content;
import com.kbi.bff.application.model.OwnerAnswer;
import com.kbi.bff.application.model.StepRequest;
import com.kbi.bff.application.port.in.RelayStepUseCase;
import com.kbi.bff.domain.Step;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Turns a request of the app into a step, and the owner's success back into an answer. */
@Component
class Relay {
  static final String KEY = "Idempotency-Key";
  static final String KEY_FORMAT = "[A-Za-z0-9._:-]{1,100}";

  private final RelayStepUseCase steps;

  Relay(RelayStepUseCase steps) {
    this.steps = steps;
  }

  /** A step whose body, if it has one, was read as JSON; the owner checks what it says. */
  ResponseEntity<byte[]> json(
      Step step,
      HttpServletRequest request,
      @Nullable String idempotencyKey,
      byte @Nullable [] body,
      UUID... ids) {
    Content content =
        body == null
            ? Content.none()
            : new Content(request.getContentType(), body.length, new ByteArrayInputStream(body));
    return send(step, request, idempotencyKey, content, names(ids));
  }

  /** A file, which is read from the connection while it is sent on and kept nowhere. */
  ResponseEntity<byte[]> file(Step step, HttpServletRequest request, List<String> ids)
      throws IOException {
    long length = request.getContentLengthLong();
    if (length <= 0) {
      throw new ResponseStatusException(HttpStatus.LENGTH_REQUIRED, "The file needs a length.");
    }
    var content = new Content(request.getContentType(), length, request.getInputStream());
    return send(step, request, null, content, ids);
  }

  ResponseEntity<byte[]> send(
      Step step,
      HttpServletRequest request,
      @Nullable String idempotencyKey,
      Content content,
      List<String> ids) {
    OwnerAnswer answer =
        steps.relay(
            new StepRequest(
                step, ids, request.getHeader(HttpHeaders.AUTHORIZATION), idempotencyKey, content));
    var response = ResponseEntity.status(answer.status());
    String type = answer.contentType();
    if (type != null) {
      response.header(HttpHeaders.CONTENT_TYPE, type);
    }
    return response.body(answer.body());
  }

  static List<String> names(UUID... ids) {
    return Arrays.stream(ids).map(UUID::toString).toList();
  }
}

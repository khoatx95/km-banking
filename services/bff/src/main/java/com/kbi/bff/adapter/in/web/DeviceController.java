package com.kbi.bff.adapter.in.web;

import com.kbi.bff.application.model.Content;
import com.kbi.bff.domain.Step;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Pattern;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** What the app's device sends: files to document, and push messages to notification. */
@RestController
@RequestMapping("/v1/applications/{applicationId}")
class DeviceController {
  private final Relay relay;

  DeviceController(Relay relay) {
    this.relay = relay;
  }

  /** The body is read from the connection while it is sent on, and is kept nowhere. */
  @PutMapping(
      path = "/files/{fileId}",
      consumes = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE, "application/json"})
  ResponseEntity<byte[]> upload(
      HttpServletRequest request,
      @PathVariable UUID applicationId,
      @PathVariable UUID fileId,
      @RequestParam @Pattern(regexp = "[A-Z_]{1,40}") String kind)
      throws IOException {
    long length = request.getContentLengthLong();
    if (length <= 0) {
      throw new ResponseStatusException(HttpStatus.LENGTH_REQUIRED, "The file needs a length.");
    }
    var content = new Content(request.getContentType(), length, request.getInputStream());
    return relay.send(
        Step.UPLOAD,
        request,
        null,
        content,
        List.of(applicationId.toString(), fileId.toString(), kind));
  }

  @PutMapping(path = "/push-target", consumes = MediaType.APPLICATION_JSON_VALUE)
  ResponseEntity<byte[]> pushTarget(
      HttpServletRequest request, @PathVariable UUID applicationId, @RequestBody byte[] body) {
    return relay.json(Step.PUSH_TARGET, request, null, body, applicationId);
  }

  @PostMapping("/messages/{messageId}/receipt")
  ResponseEntity<byte[]> receipt(
      HttpServletRequest request, @PathVariable UUID applicationId, @PathVariable UUID messageId) {
    return relay.json(Step.PUSH_RECEIPT, request, null, null, applicationId, messageId);
  }
}

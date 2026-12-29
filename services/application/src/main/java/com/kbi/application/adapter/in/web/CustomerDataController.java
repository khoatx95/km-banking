package com.kbi.application.adapter.in.web;

import com.kbi.application.application.model.DataVersion;
import com.kbi.application.application.model.Recorded;
import com.kbi.application.application.port.in.CustomerDataUseCase;
import com.kbi.application.domain.DataSource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Customer data of an application. */
@RestController
@RequestMapping("/v1/applications/{applicationId}")
class CustomerDataController {
  private final CustomerDataUseCase data;
  private final SourceWriters writers;

  CustomerDataController(CustomerDataUseCase data, SourceWriters writers) {
    this.data = data;
    this.writers = writers;
  }

  @PostMapping("/data-versions")
  ResponseEntity<DataVersionResponse> change(
      @PathVariable UUID applicationId,
      @RequestHeader("Idempotency-Key") @Pattern(regexp = Requests.KEY) String idempotencyKey,
      @Valid @RequestBody DataChangeBody body,
      @AuthenticationPrincipal Jwt caller) {
    String client = Requests.client(caller);
    DataSource source = body.source();
    if (!writers.mayWrite(client, source)) {
      throw new AccessDeniedException("this caller does not write values of this source");
    }
    Recorded<DataVersion> recorded =
        data.change(applicationId, source, body.values().byField(), client, idempotencyKey);
    return ResponseEntity.status(recorded.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(DataVersionResponse.of(recorded.value()));
  }

  @GetMapping("/data-versions")
  DataVersionPageResponse versions(
      @PathVariable UUID applicationId,
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
      @AuthenticationPrincipal Jwt caller) {
    return DataVersionPageResponse.of(
        data.versions(applicationId, cursor, limit, Requests.client(caller)));
  }

  @GetMapping("/data")
  DataVersionResponse current(
      @PathVariable UUID applicationId, @AuthenticationPrincipal Jwt caller) {
    return DataVersionResponse.of(data.current(applicationId, Requests.client(caller)));
  }
}

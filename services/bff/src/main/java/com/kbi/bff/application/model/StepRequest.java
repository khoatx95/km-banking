package com.kbi.bff.application.model;

import com.kbi.bff.domain.Step;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One request of the app.
 *
 * @param step what it is
 * @param ids the identifiers in its path and query, in the order of the owner's path
 * @param authorization the Authorization header of the app, if any
 * @param idempotencyKey the Idempotency-Key of the app, if any; passed as received
 * @param content the body
 */
public record StepRequest(
    Step step,
    List<String> ids,
    @Nullable String authorization,
    @Nullable String idempotencyKey,
    Content content) {

  /** Never prints the token. */
  @Override
  public String toString() {
    return "StepRequest[step=" + step + "]";
  }
}

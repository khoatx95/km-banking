package com.kbi.provisioning.application.model;

import com.kbi.provisioning.domain.RequestState;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Where the account opening of an application stands, in codes and counts only.
 *
 * @param tries the failed or running tries since the newest command, of at most 5
 * @param lastOutcome how the newest try ended, or nothing while none has
 */
public record OpeningStatus(
    RequestState state, int tries, @Nullable String lastOutcome, @Nullable Instant lastTriedAt) {}

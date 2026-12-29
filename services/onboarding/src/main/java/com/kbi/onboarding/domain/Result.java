package com.kbi.onboarding.domain;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The answer of a service to a command.
 *
 * @param step the step the answer belongs to
 * @param outcome the outcome code of the service
 * @param reference the check or decision it refers to, if it names one
 * @param termsDigest the digest of the signed terms, for a signature
 */
public record Result(
    Step step, String outcome, @Nullable UUID reference, @Nullable String termsDigest) {}

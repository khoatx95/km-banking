package com.kbi.risk.domain;

import org.jspecify.annotations.Nullable;

/**
 * The inputs of one decision. They are stored with it, so that the decision can be repeated
 * (PRD-001 FR-029).
 *
 * @param ekyc absent when the command named no eKYC check or there is none for the application
 * @param screening absent in the same way
 * @param simOwner the result of the number owner check
 */
public record Facts(
    @Nullable EkycFacts ekyc, @Nullable ScreeningFacts screening, SimOwner simOwner) {}

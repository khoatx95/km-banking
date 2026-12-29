package com.kbi.onboarding.application.model;

import com.kbi.onboarding.domain.Step;
import java.time.Instant;
import java.util.UUID;

/** A command that was sent and not yet answered. */
public record OpenCommand(UUID commandId, Step step, int sent, Instant openedAt) {}

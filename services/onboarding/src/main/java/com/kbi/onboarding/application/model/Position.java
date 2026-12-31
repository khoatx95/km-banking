package com.kbi.onboarding.application.model;

import java.time.Instant;
import java.util.UUID;

/** Where a page of a list ends: the next page starts after this application. */
public record Position(Instant since, UUID applicationId) {}

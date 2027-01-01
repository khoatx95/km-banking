package com.kbi.identity.application.model;

import com.kbi.identity.domain.OwnerOutcome;
import java.util.UUID;

/** The stored answer to a command to check the owner of the number. */
public record OwnerCheck(UUID commandId, OwnerOutcome outcome) {}

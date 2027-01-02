package com.kbi.identity.application.model;

import java.util.UUID;

/** A SIM owner check that is due. */
public record OwnerCheckTask(UUID recoveryId, UUID commandId) {}

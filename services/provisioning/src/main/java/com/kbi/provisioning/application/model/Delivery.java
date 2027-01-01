package com.kbi.provisioning.application.model;

import java.util.UUID;

/** Which event arrived: its ID, application and number in its topic. */
public record Delivery(UUID eventId, UUID applicationId, long sequence) {}

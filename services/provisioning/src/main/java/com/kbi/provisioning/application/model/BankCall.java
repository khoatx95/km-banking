package com.kbi.provisioning.application.model;

import java.util.UUID;

/**
 * One call of core banking. The application is the unique reference in the core banking system
 * (PRD-001 FR-036); the reference makes the call itself unique at integration.
 *
 * @param applicationId the application
 * @param reference the reference of the call
 */
public record BankCall(UUID applicationId, String reference) {}

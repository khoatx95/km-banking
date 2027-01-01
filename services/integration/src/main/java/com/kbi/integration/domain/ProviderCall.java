package com.kbi.integration.domain;

import java.util.UUID;

/**
 * What a provider is told about the operation, beside its own data.
 *
 * @param operationId the operation at the integration service
 * @param applicationId the onboarding application, which core banking keeps as external reference
 * @param reference the caller's reference, sent as message reference
 */
public record ProviderCall(UUID operationId, UUID applicationId, String reference) {}

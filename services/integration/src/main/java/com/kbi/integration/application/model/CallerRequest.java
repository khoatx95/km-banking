package com.kbi.integration.application.model;

import java.util.UUID;

/**
 * Who asks for an operation, for which application and under which reference of the caller.
 *
 * @param caller the calling service
 */
public record CallerRequest(String caller, UUID applicationId, String reference) {}

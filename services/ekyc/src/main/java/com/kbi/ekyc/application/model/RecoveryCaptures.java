package com.kbi.ekyc.application.model;

import java.util.UUID;

/**
 * The newest capture of each kind of a recovery.
 *
 * @param portraitSha256 the SHA-256 of the portrait file, as the document service recorded it
 */
public record RecoveryCaptures(UUID selfie, UUID portrait, UUID chip, String portraitSha256) {}

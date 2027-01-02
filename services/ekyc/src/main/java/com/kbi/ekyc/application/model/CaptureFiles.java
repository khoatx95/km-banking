package com.kbi.ekyc.application.model;

import java.util.UUID;

/**
 * The newest file of each kind that a check needs.
 *
 * @param portraitSha256 the SHA-256 of the portrait file, as the document service recorded it
 */
public record CaptureFiles(
    UUID front, UUID back, UUID selfie, UUID portrait, UUID chip, String portraitSha256) {}

package com.kbi.ekyc.application.model;

import java.util.UUID;

/** The newest file of each kind that a check needs. */
public record CaptureFiles(UUID front, UUID back, UUID selfie, UUID portrait, UUID chip) {}

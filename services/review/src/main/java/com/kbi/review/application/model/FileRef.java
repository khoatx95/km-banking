package com.kbi.review.application.model;

import java.time.Instant;
import java.util.UUID;

/** A file of an application, without its content. */
public record FileRef(UUID fileId, String kind, Instant uploadedAt) {}

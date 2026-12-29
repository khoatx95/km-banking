package com.kbi.application.application.model;

import com.kbi.application.domain.CustomerData;
import com.kbi.application.domain.DataSource;
import java.time.Instant;
import java.util.UUID;

/** A version of the customer data: what was known after one change, and who made it. */
public record DataVersion(
    UUID applicationId,
    int version,
    DataSource source,
    CustomerData data,
    Instant recordedAt,
    String recordedBy) {}

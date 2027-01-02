package com.kbi.notification.application.model;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What is known of a recovery; nothing of it before identity told. */
public record KnownRecovery(@Nullable String status, @Nullable UUID applicationId) {}

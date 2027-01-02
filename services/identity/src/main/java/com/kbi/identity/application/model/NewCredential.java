package com.kbi.identity.application.model;

import com.kbi.identity.domain.Passkey;
import org.jspecify.annotations.Nullable;

/** The new device key of a recovery, and its passkey once registered. */
public record NewCredential(String deviceKey, @Nullable Passkey passkey) {}

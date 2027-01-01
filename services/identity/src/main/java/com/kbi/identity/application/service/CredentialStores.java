package com.kbi.identity.application.service;

import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.application.port.out.OwnerChecks;
import com.kbi.identity.application.port.out.Passkeys;

/** The stored credentials that a command can change. */
public record CredentialStores(Devices devices, Passkeys passkeys, OwnerChecks ownerChecks) {}

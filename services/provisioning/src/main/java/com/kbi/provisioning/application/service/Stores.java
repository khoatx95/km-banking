package com.kbi.provisioning.application.service;

import com.kbi.provisioning.application.port.out.AuditTrail;
import com.kbi.provisioning.application.port.out.Events;
import com.kbi.provisioning.application.port.out.Inbox;
import com.kbi.provisioning.application.port.out.Requests;
import com.kbi.provisioning.application.port.out.Signals;
import com.kbi.provisioning.application.port.out.UnitOfWork;

/**
 * What the two commands of onboarding write.
 *
 * @param unitOfWork the transaction
 * @param inbox the events already processed
 * @param requests the requests
 * @param events the events to publish
 * @param audit the audit trail
 * @param signals the measurements
 */
public record Stores(
    UnitOfWork unitOfWork,
    Inbox inbox,
    Requests requests,
    Events events,
    AuditTrail audit,
    Signals signals) {}

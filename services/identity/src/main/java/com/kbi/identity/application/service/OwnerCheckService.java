package com.kbi.identity.application.service;

import com.kbi.identity.application.model.OwnerCheck;
import com.kbi.identity.application.model.Subscriber;
import com.kbi.identity.application.port.in.CustomerContactUseCase;
import com.kbi.identity.application.port.out.CustomerDataGateway;
import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.application.port.out.OwnerChecks;
import com.kbi.identity.application.port.out.SimOwnerGateway;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.domain.OwnerOutcome;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import java.util.UUID;

/** Finds out who the number is registered to; the services that are asked own their data. */
public class OwnerCheckService implements CustomerContactUseCase {
  private final Devices devices;
  private final Subjects subjects;
  private final OwnerChecks checks;
  private final CustomerDataGateway customerData;
  private final SimOwnerGateway operator;

  /** Creates the owner check service from its collaborators. */
  public OwnerCheckService(
      Devices devices,
      Subjects subjects,
      OwnerChecks checks,
      CustomerDataGateway customerData,
      SimOwnerGateway operator) {
    this.devices = devices;
    this.subjects = subjects;
    this.checks = checks;
    this.customerData = customerData;
    this.operator = operator;
  }

  @Override
  public OwnerOutcome ownerOutcome(UUID applicationId) {
    return checks
        .find(applicationId)
        .map(OwnerCheck::outcome)
        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }

  @Override
  public String phoneNumber(UUID applicationId) {
    return devices
        .binding(applicationId)
        .flatMap(binding -> subjects.phoneNumber(binding.subjectId()))
        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
  }

  /** The answer for the command: the stored one, or a new one from the operator. */
  OwnerCheck check(UUID applicationId, UUID commandId) {
    var stored = checks.find(applicationId).filter(found -> found.commandId().equals(commandId));
    if (stored.isPresent()) {
      return stored.get();
    }
    String number = phoneNumber(applicationId);
    var identity = customerData.identity(applicationId);
    // Without an identity number the operator cannot be asked: the rules treat that as review.
    OwnerOutcome outcome =
        identity
            .map(given ->
                operator.check(
                    applicationId,
                    commandId.toString(),
                    new Subscriber(number, given.identityNumber(), given.fullName())))
            .orElse(OwnerOutcome.UNAVAILABLE);
    return new OwnerCheck(commandId, outcome);
  }
}

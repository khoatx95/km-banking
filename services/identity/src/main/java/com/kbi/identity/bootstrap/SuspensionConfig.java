package com.kbi.identity.bootstrap;

import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.Challenges;
import com.kbi.identity.application.port.out.DeviceSignatures;
import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.application.port.out.Events;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.PasskeyCeremony;
import com.kbi.identity.application.port.out.Passkeys;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.application.port.out.StepRequests;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.application.port.out.Verifications;
import com.kbi.identity.application.service.AuthenticationService;
import com.kbi.identity.application.service.DeviceProofs;
import com.kbi.identity.application.service.SuspensionService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the use cases of suspensions and authentication checks (SAD-005). */
@Configuration(proxyBeanMethods = false)
class SuspensionConfig {
  @Bean
  SuspensionService suspensionService(SuspensionService.Ports ports, Clock clock) {
    return new SuspensionService(ports, clock);
  }

  @Bean
  SuspensionService.Ports suspensionPorts(
      UnitOfWork unitOfWork,
      Verifications verifications,
      Subjects subjects,
      Suspensions suspensions,
      StepRequests requests,
      OneTimeSecrets secrets,
      Events events,
      AuditTrail audit,
      Signals signals) {
    return new SuspensionService.Ports(
        unitOfWork,
        verifications,
        subjects,
        suspensions,
        requests,
        secrets,
        events,
        audit,
        signals);
  }

  @Bean
  AuthenticationService authenticationService(
      AuthenticationService.Ports ports, DeviceProofs proofs, Clock clock) {
    return new AuthenticationService(ports, proofs, clock);
  }

  @Bean
  AuthenticationService.Ports authenticationPorts(
      UnitOfWork unitOfWork,
      AuthenticationService.DeviceStores devices,
      Challenges challenges,
      Suspensions suspensions,
      Subjects subjects,
      AuditTrail audit,
      Signals signals) {
    return new AuthenticationService.Ports(
        unitOfWork, devices, challenges, suspensions, subjects, audit, signals);
  }

  @Bean
  AuthenticationService.DeviceStores authenticationStores(
      Devices devices, Passkeys passkeys, DeviceSignatures signatures, PasskeyCeremony ceremony) {
    return new AuthenticationService.DeviceStores(devices, passkeys, signatures, ceremony);
  }
}

package com.kbi.identity.bootstrap;

import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.Challenges;
import com.kbi.identity.application.port.out.CodeQueue;
import com.kbi.identity.application.port.out.DeviceSignatures;
import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.PasskeyCeremony;
import com.kbi.identity.application.port.out.Passkeys;
import com.kbi.identity.application.port.out.RecoveryCredentials;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.application.port.out.SmsGateway;
import com.kbi.identity.application.port.out.StepTokens;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.application.port.out.Verifications;
import com.kbi.identity.application.service.CodeSendingService;
import com.kbi.identity.application.service.DeviceProofs;
import com.kbi.identity.application.service.DeviceService;
import com.kbi.identity.application.service.KeyService;
import com.kbi.identity.application.service.PasskeyService;
import com.kbi.identity.application.service.PasskeySteps;
import com.kbi.identity.application.service.PhoneService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the use cases of phone verification, devices and passkeys. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfig {
  @Bean
  PhoneService phoneService(
      UnitOfWork unitOfWork,
      Verifications verifications,
      Subjects subjects,
      OneTimeSecrets secrets,
      Signals signals,
      Clock clock) {
    return new PhoneService(unitOfWork, verifications, subjects, secrets, signals, clock);
  }

  @Bean
  CodeSendingService codeSendingService(
      UnitOfWork unitOfWork, CodeQueue queue, SmsGateway sms, Clock clock) {
    return new CodeSendingService(unitOfWork, queue, sms, clock);
  }

  @Bean
  DeviceProofs deviceProofs(
      DeviceSignatures signatures,
      StepTokens tokens,
      OneTimeSecrets secrets,
      Subjects subjects,
      Signals signals,
      RecoveryCredentials replaced) {
    return new DeviceProofs(signatures, tokens, secrets, subjects, signals, replaced);
  }

  @Bean
  DeviceService deviceService(
      UnitOfWork unitOfWork,
      Devices devices,
      Challenges challenges,
      DeviceProofs proofs,
      Suspensions suspensions,
      AuditTrail audit,
      Clock clock) {
    return new DeviceService(unitOfWork, devices, challenges, proofs, suspensions, audit, clock);
  }

  @Bean
  PasskeySteps passkeySteps(
      PasskeyCeremony ceremony, DeviceProofs proofs, AuditTrail audit, Signals signals) {
    return new PasskeySteps(ceremony, proofs, audit, signals);
  }

  @Bean
  PasskeyService passkeyService(
      UnitOfWork unitOfWork,
      Devices devices,
      Challenges challenges,
      Passkeys passkeys,
      PasskeySteps steps,
      Clock clock) {
    return new PasskeyService(unitOfWork, devices, challenges, passkeys, steps, clock);
  }

  @Bean
  KeyService keyService(StepTokens tokens) {
    return new KeyService(tokens);
  }
}

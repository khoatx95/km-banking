package com.kbi.document.bootstrap;

import com.kbi.document.application.port.out.ApplicantGateway;
import com.kbi.document.application.port.out.ApplicationKeys;
import com.kbi.document.application.port.out.AuditTrail;
import com.kbi.document.application.port.out.Events;
import com.kbi.document.application.port.out.FileCipher;
import com.kbi.document.application.port.out.Files;
import com.kbi.document.application.port.out.Grants;
import com.kbi.document.application.port.out.Inbox;
import com.kbi.document.application.port.out.KeyService;
import com.kbi.document.application.port.out.ObjectStore;
import com.kbi.document.application.port.out.PendingDeletions;
import com.kbi.document.application.port.out.Policies;
import com.kbi.document.application.port.out.RecoveryGateway;
import com.kbi.document.application.port.out.Signals;
import com.kbi.document.application.port.out.SignatureGateway;
import com.kbi.document.application.port.out.Signings;
import com.kbi.document.application.port.out.TermsCatalog;
import com.kbi.document.application.port.out.UnitOfWork;
import com.kbi.document.application.service.DeletionService;
import com.kbi.document.application.service.FileService;
import com.kbi.document.application.service.GrantService;
import com.kbi.document.application.service.PolicyService;
import com.kbi.document.application.service.RecoveryFileService;
import com.kbi.document.application.service.SigningService;
import com.kbi.document.application.service.Vault;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The use cases of files, grants and signing. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfig {
  @Bean
  Vault vault(
      UnitOfWork unitOfWork,
      ApplicationKeys keys,
      KeyService keyService,
      FileCipher cipher,
      ObjectStore objects,
      Files files) {
    return new Vault(unitOfWork, keys, keyService, cipher, objects, files);
  }

  @Bean
  FileService fileService(
      UnitOfWork unitOfWork,
      Files files,
      ApplicationKeys keys,
      ApplicantGateway applicants,
      AuditTrail audit,
      Signals signals,
      Vault vault,
      Clock clock) {
    return new FileService(
        new FileService.Ports(unitOfWork, files, keys, applicants, audit, signals), vault, clock);
  }

  @Bean
  RecoveryFileService recoveryFileService(
      UnitOfWork unitOfWork,
      Files files,
      ApplicationKeys keys,
      ApplicantGateway applicants,
      AuditTrail audit,
      Signals signals,
      RecoveryGateway recoveries,
      Vault vault,
      Clock clock) {
    var ports = new FileService.Ports(unitOfWork, files, keys, applicants, audit, signals);
    return new RecoveryFileService(ports, recoveries, vault, clock);
  }

  @Bean
  GrantService grantService(
      UnitOfWork unitOfWork,
      Files files,
      Grants grants,
      AuditTrail audit,
      Signals signals,
      Vault vault,
      Clock clock,
      ServiceProperties properties) {
    return new GrantService(
        new GrantService.Ports(unitOfWork, files, grants, audit, signals),
        vault,
        clock,
        properties.readsAtOnce());
  }

  @Bean
  SigningService.Ports signingPorts(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Signings signings,
      Files files,
      Events events,
      AuditTrail audit,
      Signals signals) {
    return new SigningService.Ports(unitOfWork, inbox, signings, files, events, audit, signals);
  }

  @Bean
  SigningService.Sources signingSources(
      TermsCatalog terms, ApplicantGateway applicants, SignatureGateway signatures) {
    return new SigningService.Sources(terms, applicants, signatures);
  }

  @Bean
  SigningService signingService(
      SigningService.Ports ports, SigningService.Sources sources, Vault vault, Clock clock) {
    return new SigningService(ports, sources, vault, clock);
  }

  @Bean
  DeletionService deletionService(
      UnitOfWork unitOfWork, PendingDeletions pending, ObjectStore objects) {
    return new DeletionService(unitOfWork, pending, objects);
  }

  @Bean
  PolicyService policyService(UnitOfWork unitOfWork, Policies policies, TermsCatalog terms) {
    return new PolicyService(unitOfWork, policies, terms);
  }
}

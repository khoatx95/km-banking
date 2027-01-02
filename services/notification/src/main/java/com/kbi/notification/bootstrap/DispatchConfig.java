package com.kbi.notification.bootstrap;

import com.kbi.notification.application.port.out.AuditTrail;
import com.kbi.notification.application.port.out.Contacts;
import com.kbi.notification.application.port.out.Events;
import com.kbi.notification.application.port.out.Gateway;
import com.kbi.notification.application.port.out.Inbox;
import com.kbi.notification.application.port.out.Messages;
import com.kbi.notification.application.port.out.Recoveries;
import com.kbi.notification.application.port.out.RetentionRepository;
import com.kbi.notification.application.port.out.Signals;
import com.kbi.notification.application.port.out.UnitOfWork;
import com.kbi.notification.application.service.DispatchService;
import com.kbi.notification.application.service.ReceiptService;
import com.kbi.notification.application.service.RecoveryService;
import com.kbi.notification.application.service.StatusService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the use cases of the messages. */
@Configuration(proxyBeanMethods = false)
class DispatchConfig {
  @Bean
  StatusService statusService(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Messages messages,
      RetentionRepository retention,
      Clock clock) {
    return new StatusService(unitOfWork, inbox, messages, retention, clock);
  }

  @Bean
  DispatchService.Records dispatchRecords(Events events, AuditTrail audit, Signals signals) {
    return new DispatchService.Records(events, audit, signals);
  }

  @Bean
  DispatchService dispatchService(
      UnitOfWork unitOfWork,
      Messages messages,
      Contacts contacts,
      Gateway gateway,
      DispatchService.Records records,
      Clock clock) {
    var senders = new DispatchService.Senders(contacts, gateway);
    return new DispatchService(unitOfWork, messages, senders, records, clock);
  }

  @Bean
  RecoveryService recoveryService(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Messages messages,
      Recoveries recoveries,
      Signals signals,
      Clock clock) {
    var stores = new RecoveryService.Stores(messages, recoveries);
    return new RecoveryService(unitOfWork, inbox, stores, signals, clock);
  }

  @Bean
  ReceiptService receiptService(UnitOfWork unitOfWork, Messages messages, Clock clock) {
    return new ReceiptService(unitOfWork, messages, clock);
  }
}

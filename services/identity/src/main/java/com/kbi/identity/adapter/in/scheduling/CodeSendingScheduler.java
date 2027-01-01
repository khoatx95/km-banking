package com.kbi.identity.adapter.in.scheduling;

import com.kbi.identity.application.port.in.SendCodesUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Sends waiting codes every half second, after their requests were answered. */
@Component
class CodeSendingScheduler {
  private final SendCodesUseCase codes;

  CodeSendingScheduler(SendCodesUseCase codes) {
    this.codes = codes;
  }

  @Scheduled(fixedDelayString = "${identity.sms.send-delay:500ms}")
  void send() {
    codes.sendDue();
  }
}

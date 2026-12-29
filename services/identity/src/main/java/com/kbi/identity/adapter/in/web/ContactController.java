package com.kbi.identity.adapter.in.web;

import com.kbi.identity.application.port.in.CustomerContactUseCase;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** What risk and notification read about an applicant (SAD-001 REST). */
@RestController
@RequestMapping("/v1/applications/{applicationId}")
class ContactController {
  private final CustomerContactUseCase contacts;

  ContactController(CustomerContactUseCase contacts) {
    this.contacts = contacts;
  }

  @GetMapping("/phone-owner-check")
  OwnerCheckResponse ownerCheck(@PathVariable UUID applicationId) {
    return new OwnerCheckResponse(contacts.ownerOutcome(applicationId).name());
  }

  @GetMapping("/contact")
  ContactResponse contact(@PathVariable UUID applicationId) {
    return new ContactResponse(contacts.phoneNumber(applicationId));
  }
}

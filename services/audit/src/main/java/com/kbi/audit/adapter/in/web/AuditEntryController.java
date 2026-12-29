package com.kbi.audit.adapter.in.web;

import com.kbi.audit.application.model.EntryPage;
import com.kbi.audit.application.port.in.SearchEntriesUseCase;
import jakarta.validation.Valid;
import java.security.Principal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The auditor's search. */
@RestController
@RequestMapping("/v1/audit-entries")
class AuditEntryController {
  private final SearchEntriesUseCase search;
  private final SearchFeature feature;

  AuditEntryController(SearchEntriesUseCase search, SearchFeature feature) {
    this.search = search;
    this.feature = feature;
  }

  @GetMapping
  EntryPageResponse entries(@Valid SearchParameters parameters, Principal auditor) {
    if (!feature.enabled()) {
      throw new SearchDisabledException();
    }
    EntryPage page = search.search(parameters.criteria(), auditor.getName());
    return new EntryPageResponse(
        page.entries().stream().map(EntryResponse::of).toList(),
        page.next() == null ? null : page.next().toString());
  }
}

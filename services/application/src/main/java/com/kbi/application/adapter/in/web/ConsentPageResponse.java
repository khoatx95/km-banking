package com.kbi.application.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kbi.application.application.model.Page;
import com.kbi.application.domain.Consent;
import java.util.List;
import org.jspecify.annotations.Nullable;

@JsonInclude(JsonInclude.Include.NON_NULL)
record ConsentPageResponse(List<ConsentResponse> items, @Nullable String nextCursor) {
  static ConsentPageResponse of(Page<Consent> page) {
    return new ConsentPageResponse(
        page.items().stream().map(ConsentResponse::of).toList(), page.nextCursor());
  }
}

package com.kbi.onboarding.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kbi.onboarding.application.model.ApplicationView;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@JsonInclude(JsonInclude.Include.NON_NULL)
record ApplicationResponse(
    UUID applicationId, String status, String nextAction, @Nullable String reasonCode) {
  static ApplicationResponse of(ApplicationView view) {
    return new ApplicationResponse(
        view.applicationId(), view.status(), view.nextAction(), view.reasonCode());
  }
}

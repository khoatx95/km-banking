package com.kbi.application.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kbi.application.application.model.DataVersion;
import com.kbi.application.application.model.Page;
import java.util.List;
import org.jspecify.annotations.Nullable;

@JsonInclude(JsonInclude.Include.NON_NULL)
record DataVersionPageResponse(List<DataVersionResponse> items, @Nullable String nextCursor) {
  static DataVersionPageResponse of(Page<DataVersion> page) {
    return new DataVersionPageResponse(
        page.items().stream().map(DataVersionResponse::of).toList(), page.nextCursor());
  }
}

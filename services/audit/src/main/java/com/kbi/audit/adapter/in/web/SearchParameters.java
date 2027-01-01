package com.kbi.audit.adapter.in.web;

import com.kbi.audit.application.model.SearchCriteria;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The query of a search. */
public record SearchParameters(
    @Nullable UUID applicationId,
    @Nullable @Pattern(regexp = "[A-Za-z0-9._:-]{1,100}") String actor,
    @Nullable @Pattern(regexp = "[a-z0-9-]{1,60}") String action,
    @Nullable Instant from,
    @Nullable Instant to,
    @Nullable @Pattern(regexp = "[0-9]{1,18}") String cursor,
    @Nullable @Min(1) @Max(100) Integer limit) {

  SearchCriteria criteria() {
    return new SearchCriteria(
        applicationId,
        actor,
        action,
        from,
        to,
        cursor == null ? null : Long.valueOf(cursor),
        limit == null ? 20 : limit);
  }
}

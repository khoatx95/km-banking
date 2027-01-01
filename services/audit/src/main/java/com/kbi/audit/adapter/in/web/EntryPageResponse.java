package com.kbi.audit.adapter.in.web;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** A page of entries, newest first; {@code nextCursor} is absent on the last page. */
public record EntryPageResponse(List<EntryResponse> items, @Nullable String nextCursor) {}

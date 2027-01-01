package com.kbi.review.adapter.in.web;

import com.kbi.review.application.model.QueuePage;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One page of the queue. */
record QueueResponse(List<CaseResponse> items, @Nullable UUID nextCursor) {
  static QueueResponse of(QueuePage page, String reviewer) {
    return new QueueResponse(
        page.items().stream().map(found -> CaseResponse.of(found, reviewer)).toList(),
        page.nextCursor());
  }
}

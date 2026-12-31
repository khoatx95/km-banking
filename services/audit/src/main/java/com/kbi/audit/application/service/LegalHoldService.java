package com.kbi.audit.application.service;

import com.kbi.audit.application.model.HoldPage;
import com.kbi.audit.application.model.HoldPosition;
import com.kbi.audit.application.model.HoldView;
import com.kbi.audit.application.port.in.LegalHoldUseCase;
import com.kbi.audit.application.port.out.HoldEventPublisher;
import com.kbi.audit.application.port.out.LegalHoldRepository;
import com.kbi.audit.application.port.out.RetentionRepository;
import com.kbi.audit.application.port.out.UnitOfWork;
import com.kbi.audit.domain.AuditFact;
import com.kbi.audit.domain.HoldChange;
import com.kbi.audit.domain.HoldConflictException;
import com.kbi.audit.domain.HoldStatus;
import com.kbi.audit.domain.HoldTerms;
import com.kbi.audit.domain.LegalHoldRequest;
import com.kbi.audit.domain.SamePersonException;
import com.kbi.audit.domain.Signoff;
import com.kbi.audit.domain.UnknownHoldException;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One compliance person requests a change and another confirms it (FR-026). */
public class LegalHoldService implements LegalHoldUseCase {
  private final UnitOfWork unitOfWork;
  private final LegalHoldRepository holds;
  private final RetentionRepository retention;
  private final HoldEventPublisher events;
  private final Journal journal;
  private final Clock clock;
  private final Set<String> holders;

  /** Creates the legal hold service from its collaborators. */
  public LegalHoldService(
      UnitOfWork unitOfWork,
      LegalHoldRepository holds,
      RetentionRepository retention,
      HoldEventPublisher events,
      Journal journal,
      Clock clock,
      List<String> holders) {
    this.unitOfWork = unitOfWork;
    this.holds = holds;
    this.retention = retention;
    this.events = events;
    this.journal = journal;
    this.clock = clock;
    this.holders = Set.copyOf(holders);
  }

  @Override
  public HoldView request(UUID applicationId, HoldTerms terms, String person) {
    return unitOfWork.execute(() -> {
      Optional<LegalHoldRequest> open = holds.pending(applicationId, terms.change());
      if (open.isPresent()) {
        return view(repeated(open.get(), terms, person));
      }
      LegalHoldRequest request =
          new LegalHoldRequest(
              UUID.randomUUID(), applicationId, terms, new Signoff(person, clock.instant()), null);
      holds.insert(request);
      record(person, "legal-hold-requested", request);
      return view(request);
    });
  }

  @Override
  public HoldView confirm(UUID requestId, String person) {
    try {
      return unitOfWork.execute(() -> view(confirmed(requestId, person)));
    } catch (SamePersonException refused) {
      unitOfWork.execute(() -> {
        LegalHoldRequest request = existing(requestId);
        record(person, "legal-hold-confirmation-refused", request);
        return request;
      });
      throw refused;
    }
  }

  @Override
  public HoldPage list(HoldStatus status, @Nullable HoldPosition after, int limit) {
    return unitOfWork.execute(() -> {
      // One more than asked tells whether another page follows.
      List<LegalHoldRequest> found = holds.list(status, holders, after, limit + 1);
      List<HoldView> views = found.stream().limit(limit).map(this::view).toList();
      if (found.size() <= limit) {
        return new HoldPage(views, null);
      }
      LegalHoldRequest last = found.get(limit - 1);
      return new HoldPage(views, new HoldPosition(last.requested().at(), last.id()));
    });
  }

  @Override
  public HoldView find(UUID requestId) {
    return unitOfWork.execute(() -> view(existing(requestId)));
  }

  private LegalHoldRequest confirmed(UUID requestId, String person) {
    LegalHoldRequest request = existing(requestId);
    Signoff earlier = request.confirmed();
    if (earlier != null && earlier.person().equals(person)) {
      return request;
    }
    LegalHoldRequest done = request.confirmedBy(new Signoff(person, clock.instant()));
    holds.confirm(done);
    retention.held(done.applicationId(), done.terms().change() == HoldChange.PLACE);
    events.changed(done);
    record(person, "legal-hold-confirmed", done);
    return done;
  }

  private static LegalHoldRequest repeated(LegalHoldRequest open, HoldTerms terms, String person) {
    if (!open.terms().equals(terms) || !open.requested().person().equals(person)) {
      throw new HoldConflictException("another request for this application is waiting");
    }
    return open;
  }

  private LegalHoldRequest existing(UUID requestId) {
    return holds.find(requestId).orElseThrow(UnknownHoldException::new);
  }

  private void record(String person, String action, LegalHoldRequest request) {
    journal.write(
        new AuditFact(
            person,
            action,
            request.terms().change().name(),
            List.of(request.terms().reason().name()),
            null,
            request.id().toString()),
        request.applicationId());
  }

  private HoldView view(LegalHoldRequest request) {
    Set<String> applied = holds.appliedBy(request.id());
    Set<String> awaited = new HashSet<>(holders);
    awaited.removeAll(applied);
    return new HoldView(request, applied, awaited);
  }
}

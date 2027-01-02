package com.kbi.document.application.service;

import com.kbi.document.application.model.Delivery;
import com.kbi.document.application.model.StartedSigning;
import com.kbi.document.application.model.StoredObject;
import com.kbi.document.application.port.in.SigningUseCase;
import com.kbi.document.application.port.out.ApplicantGateway;
import com.kbi.document.application.port.out.AuditTrail;
import com.kbi.document.application.port.out.Events;
import com.kbi.document.application.port.out.Files;
import com.kbi.document.application.port.out.Inbox;
import com.kbi.document.application.port.out.Signals;
import com.kbi.document.application.port.out.SignatureGateway;
import com.kbi.document.application.port.out.Signings;
import com.kbi.document.application.port.out.TermsCatalog;
import com.kbi.document.application.port.out.UnitOfWork;
import com.kbi.document.domain.AuditFact;
import com.kbi.document.domain.FileKind;
import com.kbi.document.domain.MediaType;
import com.kbi.document.domain.Signing;
import com.kbi.document.domain.SigningState;
import com.kbi.document.domain.StoredFile;
import com.kbi.document.domain.Terms;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Has the customer sign the terms that they saw, and keeps the signed file with its evidence. Other
 * services are called outside the transaction.
 */
public class SigningService implements SigningUseCase {
  private static final int BATCH = 50;

  private final Ports ports;
  private final Sources sources;
  private final Vault vault;
  private final Clock clock;

  /** What the signing service records through. */
  public record Ports(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Signings signings,
      Files files,
      Events events,
      AuditTrail audit,
      Signals signals) {}

  /** What it asks: the terms, the applicant's name and the signing provider. */
  public record Sources(
      TermsCatalog terms, ApplicantGateway applicants, SignatureGateway signatures) {}

  /** Creates the signing service from its collaborators. */
  public SigningService(Ports ports, Sources sources, Vault vault, Clock clock) {
    this.ports = ports;
    this.sources = sources;
    this.vault = vault;
    this.clock = clock;
  }

  @Override
  public void requested(Delivery delivery, UUID commandId, String version, String digest) {
    UUID applicationId = delivery.applicationId();
    Optional<Signing> known =
        ports.unitOfWork().execute(() -> ports.signings().answering(applicationId, commandId));
    if (known.isPresent()) {
      if (known.get().state() == SigningState.SIGNED) {
        once(delivery, () -> ports.events().termsSigned(applicationId, commandId, digest));
      }
      return;
    }
    Optional<Terms> terms =
        sources.terms().version(version).filter(found -> found.digest().equals(digest));
    if (terms.isEmpty()) {
      // Nothing that the customer did not see is ever signed.
      once(delivery, () -> ports.signals().termsRefused());
      return;
    }
    Optional<StartedSigning> started =
        sources
            .applicants()
            .fullName(applicationId)
            .flatMap(name ->
                sources.signatures().start(applicationId, commandId.toString(), digest, name));
    if (started.isEmpty()) {
      // No result is published: onboarding sends the command again.
      ports.signals().signingPostponed();
      return;
    }
    var signing =
        new Signing(
            applicationId,
            commandId,
            version,
            digest,
            started.get().accepted() ? SigningState.STARTED : SigningState.DECLINED,
            started.get().operationId(),
            started.get().providerReference());
    once(
        delivery,
        () -> {
          ports.signings().add(signing);
          record("signing-started", signing);
        });
  }

  @Override
  public void completed(Delivery delivery, UUID operationId, boolean signed) {
    Optional<Signing> confirmed =
        ports
            .unitOfWork()
            .execute(() -> {
              if (!ports.inbox().firstTime(delivery.eventId())) {
                return ports.signings().startedBy(operationId);
              }
              // A result that arrives before its start is recorded is delivered again.
              Signing signing =
                  ports
                      .signings()
                      .startedBy(operationId)
                      .orElseThrow(() -> new IllegalStateException("no signing for the result"));
              if (signing.state() != SigningState.STARTED) {
                return Optional.of(signing);
              }
              Signing next = signing.in(signed ? SigningState.CONFIRMED : SigningState.DECLINED);
              ports.signings().update(next);
              record("signing-answered", next);
              return Optional.of(next);
            });
    confirmed.filter(signing -> signing.state() == SigningState.CONFIRMED).ifPresent(this::finish);
  }

  @Override
  public void voidRequested(Delivery delivery, UUID commandId) {
    UUID applicationId = delivery.applicationId();
    once(
        delivery,
        () -> {
          ports.signings().voidAll(applicationId);
          ports.events().termsVoided(applicationId, commandId);
          ports.audit().write(AuditFact.done("document", "terms-voided"), applicationId);
        });
  }

  @Override
  public int finishConfirmed() {
    int finished = 0;
    for (Signing signing : ports.unitOfWork().execute(() -> ports.signings().confirmed(BATCH))) {
      if (finish(signing)) {
        finished++;
      }
    }
    return finished;
  }

  /** Stores the signed terms and their evidence, then says so. Left for later when it cannot. */
  private boolean finish(Signing signing) {
    UUID applicationId = signing.applicationId();
    String reference = signing.providerReference();
    Optional<byte[]> evidence =
        reference == null
            ? Optional.empty()
            : sources
                .signatures()
                .evidence(applicationId, signing.commandId() + "-evidence", reference);
    Optional<Terms> terms =
        sources
            .terms()
            .version(signing.termsVersion())
            .filter(found -> found.digest().equals(signing.termsDigest()));
    if (evidence.isEmpty() || terms.isEmpty()) {
      ports.signals().signingPostponed();
      return false;
    }
    keep(signing, FileKind.SIGNED_TERMS, terms.get().content());
    keep(signing, FileKind.SIGNATURE_EVIDENCE, evidence.get());
    return ports
        .unitOfWork()
        .execute(() -> {
          var current = ports.signings().startedBy(signing.operationId());
          if (current.isEmpty() || current.get().state() != SigningState.CONFIRMED) {
            return false;
          }
          Signing signed = current.get().in(SigningState.SIGNED);
          ports.signings().update(signed);
          ports.events().termsSigned(applicationId, signed.commandId(), signed.termsDigest());
          record("terms-signed", signed);
          return true;
        });
  }

  private void keep(Signing signing, FileKind kind, byte[] content) {
    // The same signing always names the same file, so that a repeat replaces nothing.
    UUID fileId =
        UUID.nameUUIDFromBytes((signing.commandId() + "|" + kind).getBytes(StandardCharsets.UTF_8));
    var file =
        new StoredFile(
            fileId,
            signing.applicationId(),
            kind,
            MediaType.of(content).orElse(MediaType.TEXT),
            Vault.digest(content),
            content.length,
            clock.instant().truncatedTo(ChronoUnit.MICROS),
            null);
    boolean stored =
        ports
            .unitOfWork()
            .execute(() -> {
              ports.files().add(file);
              return ports.files().stored(fileId);
            });
    if (!stored) {
      StoredObject object = vault.store(file, content);
      ports.unitOfWork().execute(() -> ports.files().markStored(fileId, object));
    }
  }

  private void record(String action, Signing signing) {
    ports
        .audit()
        .write(
            new AuditFact(
                "document",
                action,
                signing.state().name(),
                List.of(signing.termsVersion()),
                signing.commandId().toString()),
            signing.applicationId());
    ports.signals().signing(signing.state());
  }

  private void once(Delivery delivery, Runnable effect) {
    ports
        .unitOfWork()
        .execute(() -> {
          boolean first = ports.inbox().firstTime(delivery.eventId());
          if (first) {
            effect.run();
          }
          return first;
        });
  }
}

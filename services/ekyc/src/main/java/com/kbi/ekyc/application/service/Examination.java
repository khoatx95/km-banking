package com.kbi.ekyc.application.service;

import com.kbi.ekyc.application.model.CaptureFiles;
import com.kbi.ekyc.application.model.Score;
import com.kbi.ekyc.application.model.TextResult;
import com.kbi.ekyc.application.port.out.Captures;
import com.kbi.ekyc.application.port.out.CustomerData;
import com.kbi.ekyc.application.port.out.Verification;
import com.kbi.ekyc.domain.ChipData;
import com.kbi.ekyc.domain.ChipFile;
import com.kbi.ekyc.domain.ChipIntegrity;
import com.kbi.ekyc.domain.EkycCheck;
import com.kbi.ekyc.domain.Findings;
import com.kbi.ekyc.domain.Refusal;
import com.kbi.ekyc.domain.RefusedException;
import com.kbi.ekyc.domain.Registered;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Asks the other systems about the newest captures of an application. */
public class Examination {
  private final Captures captures;
  private final CustomerData customerData;
  private final Verification verification;

  /** Creates the examination from the services it asks. */
  public Examination(Captures captures, CustomerData customerData, Verification verification) {
    this.captures = captures;
    this.customerData = customerData;
    this.verification = verification;
  }

  /**
   * What was captured and what the other systems say about it.
   *
   * @param chip the data of the chip; absent when there was nothing to check
   * @param findings the answers
   * @param problem why there is nothing to check; absent otherwise
   */
  public record Examined(
      @Nullable ChipData chip, @Nullable Findings findings, @Nullable String problem) {
    static Examined nothing(String problem) {
      return new Examined(null, null, problem);
    }
  }

  /** Examines the captures; refuses when a system cannot be used now. */
  public Examined examine(UUID applicationId, UUID commandId) {
    Optional<CaptureFiles> files = captures.newest(applicationId);
    if (files.isEmpty()) {
      return Examined.nothing(EkycCheck.CAPTURE_MISSING);
    }
    try {
      return examine(applicationId, commandId.toString(), files.get());
    } catch (RefusedException refused) {
      if (refused.refusal() == Refusal.UNREADABLE) {
        // The same files give the same answer: the applicant has to capture again.
        return Examined.nothing("capture-unreadable");
      }
      throw refused;
    }
  }

  private Examined examine(UUID applicationId, String reference, CaptureFiles files) {
    Optional<ChipFile> uploaded = captures.chip(applicationId, files.chip());
    if (uploaded.isEmpty()) {
      return Examined.nothing(EkycCheck.CAPTURE_MISSING);
    }
    ChipData chip = uploaded.get().claimed();
    if (chip == null) {
      return Examined.nothing(ChipIntegrity.DATA_CHANGED);
    }
    Optional<String> changed =
        verification
            .signedHashes(applicationId, reference, chip)
            .map(signed -> ChipIntegrity.problem(uploaded.get(), signed, files.portraitSha256()))
            .orElse(Optional.of(ChipIntegrity.NOT_AUTHENTIC));
    if (changed.isPresent()) {
      // Nothing of a file that cannot be trusted is used or sent on.
      return Examined.nothing(changed.get());
    }
    return examine(applicationId, reference, files, chip);
  }

  /** Asks about a chip whose data groups are the signed ones. */
  private Examined examine(
      UUID applicationId, String reference, CaptureFiles files, ChipData chip) {
    Optional<String> consent = customerData.nationalIdConsent(applicationId);
    final Registered registered =
        consent
            .flatMap(given ->
                verification.registered(applicationId, reference, chip.identityNumber(), given))
            .orElse(null);
    Optional<TextResult> text =
        verification.cardText(
            applicationId,
            reference,
            captures.vendorGrants(applicationId, files.front()),
            captures.vendorGrants(applicationId, files.back()));
    Optional<Score> attack =
        verification.attack(
            applicationId, reference, captures.vendorGrants(applicationId, files.selfie()));
    Optional<Score> likeness =
        verification.likeness(
            applicationId,
            reference,
            captures.vendorGrants(applicationId, files.portrait()),
            captures.vendorGrants(applicationId, files.selfie()));
    List<String> models = new ArrayList<>();
    text.ifPresent(read -> models.add(read.modelVersion()));
    attack.ifPresent(score -> models.add(score.modelVersion()));
    likeness.ifPresent(score -> models.add(score.modelVersion()));
    var findings =
        new Findings(
            registered,
            consent.isPresent(),
            text.map(TextResult::text).orElse(null),
            likeness.map(Score::value).orElse(null),
            attack.map(Score::value).orElse(null),
            models);
    return new Examined(chip, findings, null);
  }
}

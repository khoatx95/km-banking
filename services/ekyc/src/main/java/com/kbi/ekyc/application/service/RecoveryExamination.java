package com.kbi.ekyc.application.service;

import com.kbi.ekyc.application.model.RecoveryCaptures;
import com.kbi.ekyc.application.model.Score;
import com.kbi.ekyc.application.port.out.Captures;
import com.kbi.ekyc.application.port.out.CustomerData;
import com.kbi.ekyc.application.port.out.Verification;
import com.kbi.ekyc.domain.ChipData;
import com.kbi.ekyc.domain.ChipFile;
import com.kbi.ekyc.domain.ChipIntegrity;
import com.kbi.ekyc.domain.EkycCheck;
import com.kbi.ekyc.domain.RecoveryAssessment;
import com.kbi.ekyc.domain.Refusal;
import com.kbi.ekyc.domain.RefusedException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Asks the other systems about the newest captures of a recovery: the chip, the liveness of the new
 * selfie and its two face matches. No register and no printed card is read again (SAD-005).
 */
public class RecoveryExamination {
  private final Captures captures;
  private final CustomerData customerData;
  private final Verification verification;

  /** Creates the examination from the services it asks. */
  public RecoveryExamination(
      Captures captures, CustomerData customerData, Verification verification) {
    this.captures = captures;
    this.customerData = customerData;
    this.verification = verification;
  }

  /**
   * What was captured and what the other systems say about it.
   *
   * @param chip the verified data of the chip; absent when there was nothing to assess
   * @param measured the scores
   * @param accountNumber the identity number of the account
   * @param models the versions of the vendor's models
   * @param problem why there is nothing to assess; absent otherwise
   */
  public record Examined(
      @Nullable ChipData chip,
      RecoveryAssessment.Measured measured,
      String accountNumber,
      List<String> models,
      @Nullable String problem) {
    /** Keeps an unchangeable copy of the versions. */
    public Examined {
      models = List.copyOf(models);
    }

    static Examined nothing(String problem) {
      return new Examined(
          null, new RecoveryAssessment.Measured(null, null, null), "", List.of(), problem);
    }

    /** Never prints the data of a person. */
    @Override
    public String toString() {
      return "Examined[redacted]";
    }
  }

  /** Examines the captures; refuses when a system cannot be used now. */
  public Examined examine(UUID applicationId, UUID recoveryId, UUID commandId) {
    Optional<RecoveryCaptures> files = captures.ofRecovery(recoveryId);
    if (files.isEmpty()) {
      return Examined.nothing(EkycCheck.CAPTURE_MISSING);
    }
    try {
      return examine(applicationId, commandId.toString(), files.get());
    } catch (RefusedException refused) {
      if (refused.refusal() == Refusal.UNREADABLE) {
        return Examined.nothing("capture-unreadable");
      }
      throw refused;
    }
  }

  private Examined examine(UUID applicationId, String reference, RecoveryCaptures files) {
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
      return Examined.nothing(changed.get());
    }
    return scored(applicationId, reference, files, chip);
  }

  private Examined scored(
      UUID applicationId, String reference, RecoveryCaptures files, ChipData chip) {
    final String account = customerData.identityNumber(applicationId);
    Optional<Score> attack =
        verification.attack(applicationId, reference, grants(applicationId, files.selfie()));
    Optional<Score> chipMatch =
        verification.likeness(
            applicationId,
            reference,
            grants(applicationId, files.portrait()),
            grants(applicationId, files.selfie()));
    // Its own reference: integration answers a known one with the stored result.
    Optional<Score> onboardingMatch =
        captures
            .onboardingSelfie(applicationId)
            .flatMap(earlier ->
                verification.likeness(
                    applicationId,
                    reference + ":onboarding",
                    grants(applicationId, earlier),
                    grants(applicationId, files.selfie())));
    List<String> models = new ArrayList<>();
    attack.ifPresent(score -> models.add(score.modelVersion()));
    chipMatch.ifPresent(score -> models.add(score.modelVersion()));
    onboardingMatch.ifPresent(score -> models.add(score.modelVersion()));
    var measured =
        new RecoveryAssessment.Measured(
            attack.map(Score::value).orElse(null),
            chipMatch.map(Score::value).orElse(null),
            onboardingMatch.map(Score::value).orElse(null));
    return new Examined(chip, measured, account, models, null);
  }

  private List<String> grants(UUID applicationId, UUID fileId) {
    return captures.vendorGrants(applicationId, fileId);
  }
}

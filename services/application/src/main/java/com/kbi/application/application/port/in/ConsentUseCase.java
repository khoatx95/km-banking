package com.kbi.application.application.port.in;

import com.kbi.application.application.model.Page;
import com.kbi.application.application.model.Recorded;
import com.kbi.application.domain.Consent;
import com.kbi.application.domain.ConsentPurpose;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Recording and reading consent (PRD-001 FR-014). */
public interface ConsentUseCase {
  /** Records the consent; the same purpose and text version is recorded only once. */
  Recorded<Consent> record(
      UUID applicationId,
      ConsentPurpose purpose,
      String textVersion,
      String caller,
      String idempotencyKey);

  /** Records the consent to one recovery; the same text version is recorded once for it. */
  Recorded<Consent> recordForRecovery(
      UUID applicationId,
      UUID recoveryId,
      String textVersion,
      String caller,
      String idempotencyKey);

  /** The consents of the application, oldest first, without those to a recovery. */
  Page<Consent> list(UUID applicationId, @Nullable String cursor, int limit);
}

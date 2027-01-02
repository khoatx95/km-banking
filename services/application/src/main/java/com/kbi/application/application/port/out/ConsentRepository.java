package com.kbi.application.application.port.out;

import com.kbi.application.domain.Consent;
import com.kbi.application.domain.ConsentPurpose;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Stored consents; they are only added. */
public interface ConsentRepository {
  /** The consent for the purpose, text version and, for a recovery, the recovery. */
  Optional<Consent> find(
      UUID applicationId, ConsentPurpose purpose, String textVersion, @Nullable UUID recoveryId);

  /** The consent with the ID. */
  Optional<Consent> find(UUID applicationId, UUID consentId);

  /** Whether the purpose has been consented to in any version. */
  boolean consented(UUID applicationId, ConsentPurpose purpose);

  /** Stores the consent. */
  void add(Consent consent);

  /**
   * At most {@code limit} consents after the one with the ID, oldest first, without those to a
   * recovery.
   */
  List<Consent> page(UUID applicationId, @Nullable UUID after, int limit);
}

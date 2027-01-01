package com.kbi.screening.application.port.out;

import com.kbi.screening.application.model.PendingImport;
import com.kbi.screening.domain.BlocklistImport;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The bank's blocklist, held as keyed hashes in versions. */
public interface Blocklist {
  /** Stores a proposed list and gives it the next version number. */
  BlocklistImport propose(UUID importId, String proposedBy, List<String> numberHashes);

  /** The import, locked until the transaction ends. */
  Optional<BlocklistImport> lock(UUID importId);

  /** Records who approved the import. */
  void approve(UUID importId, String approvedBy);

  /** The approved import with the highest version, which is in force. */
  Optional<BlocklistImport> inForce();

  /**
   * At most {@code limit} unapproved imports after the version that are newer than the list in
   * force, the oldest first.
   */
  List<PendingImport> pending(long afterVersion, int limit);

  /** Whether the list of the import holds the hash. */
  boolean holds(UUID importId, String numberHash);

  /**
   * Whether the import holds these numbers and no other.
   *
   * @param importId the import
   * @param numberHashes the keyed hashes, each once
   * @return whether the content is the same
   */
  boolean holdsExactly(UUID importId, List<String> numberHashes);
}

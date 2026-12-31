package com.kbi.screening.application.service;

import com.kbi.screening.application.model.PendingImport;
import com.kbi.screening.application.model.PendingPage;
import com.kbi.screening.application.port.in.BlocklistUseCase;
import com.kbi.screening.application.port.out.AuditTrail;
import com.kbi.screening.application.port.out.Blocklist;
import com.kbi.screening.application.port.out.Hashing;
import com.kbi.screening.application.port.out.UnitOfWork;
import com.kbi.screening.domain.AuditFact;
import com.kbi.screening.domain.BlocklistImport;
import com.kbi.screening.domain.Refusal;
import com.kbi.screening.domain.RefusedException;
import java.util.List;
import java.util.UUID;

/** The two-person import of the blocklist; only hashes of the numbers are stored. */
public class BlocklistService implements BlocklistUseCase {
  private final UnitOfWork unitOfWork;
  private final Blocklist blocklist;
  private final Hashing hashing;
  private final AuditTrail audit;

  /** Creates the blocklist service from its collaborators. */
  public BlocklistService(
      UnitOfWork unitOfWork, Blocklist blocklist, Hashing hashing, AuditTrail audit) {
    this.unitOfWork = unitOfWork;
    this.blocklist = blocklist;
    this.hashing = hashing;
    this.audit = audit;
  }

  @Override
  public BlocklistImport propose(String person, UUID importId, List<String> identityNumbers) {
    List<String> hashes = identityNumbers.stream().map(hashing::hash).distinct().toList();
    return unitOfWork.execute(() -> {
      var known = blocklist.lock(importId);
      if (known.isPresent()) {
        return repeated(known.get(), person, hashes);
      }
      BlocklistImport proposed = blocklist.propose(importId, person, hashes);
      record(person, "blocklist-proposed", importId);
      return proposed;
    });
  }

  @Override
  public BlocklistImport approve(String person, UUID importId, List<String> copy) {
    List<String> hashes = copy.stream().map(hashing::hash).distinct().toList();
    return unitOfWork.execute(() -> {
      BlocklistImport proposed =
          blocklist.lock(importId).orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
      proposed.requireApprovableBy(person);
      // A list that is older than the one in force would replace it without a new look.
      if (blocklist.inForce().map(list -> list.version() > proposed.version()).orElse(false)) {
        throw new RefusedException(Refusal.NOT_PENDING);
      }
      if (!blocklist.holdsExactly(importId, hashes)) {
        throw new RefusedException(Refusal.COPY_DIFFERS);
      }
      blocklist.approve(importId, person);
      record(person, "blocklist-approved", importId);
      return new BlocklistImport(importId, proposed.version(), proposed.proposedBy(), person);
    });
  }

  @Override
  public PendingPage pending(long afterVersion, int limit) {
    return unitOfWork.execute(() -> {
      // One more than asked tells whether another page follows.
      List<PendingImport> found = blocklist.pending(afterVersion, limit + 1);
      if (found.size() <= limit) {
        return new PendingPage(found, null);
      }
      return new PendingPage(found.subList(0, limit), found.get(limit - 1).version());
    });
  }

  private BlocklistImport repeated(BlocklistImport known, String person, List<String> hashes) {
    if (!known.proposedBy().equals(person) || !blocklist.holdsExactly(known.importId(), hashes)) {
      throw new RefusedException(Refusal.OTHER_CONTENT);
    }
    return known;
  }

  private void record(String person, String action, UUID importId) {
    audit.write(new AuditFact(person, action, "COMPLETED", List.of(), importId.toString()), null);
  }
}

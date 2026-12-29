package com.kbi.screening.application.service;

import com.kbi.screening.application.port.out.Blocklist;
import com.kbi.screening.application.port.out.Hashing;
import com.kbi.screening.application.port.out.IdentityHashes;
import com.kbi.screening.domain.BlocklistImport;
import com.kbi.screening.domain.ListVersion;
import com.kbi.screening.domain.MatchSource;
import com.kbi.screening.domain.PossibleMatch;
import com.kbi.screening.domain.Screening;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Puts the findings of the other services together with what this service knows: the blocklist and
 * the other open applications. Runs within the transaction of the result.
 */
public class Matching {
  private static final String BLOCKLIST_NAME = "blocklist";
  private static final String CORE_BANKING = "core-banking";
  private static final String APPLICATIONS = "open-applications";
  private static final String WATCHLIST_DATA = "watchlist-data";
  private static final String LIVE = "live";

  private final IdentityHashes hashes;
  private final Blocklist blocklist;
  private final Hashing hashing;
  private final Clock clock;

  /** Creates the matching from its collaborators. */
  public Matching(IdentityHashes hashes, Blocklist blocklist, Hashing hashing, Clock clock) {
    this.hashes = hashes;
    this.blocklist = blocklist;
    this.hashing = hashing;
    this.clock = clock;
  }

  Screening screening(
      UUID applicationId,
      UUID commandId,
      Searches.Findings found,
      String policyVersion,
      double minimumScore) {
    String hash = hashing.hash(found.applicant().identityNumber());
    // Two applications with one number that are screened together must see each other.
    hashes.lock(hash);
    hashes.record(applicationId, hash);
    List<ListVersion> lists = new ArrayList<>();
    List<PossibleMatch> matches = new ArrayList<>();
    lists.add(new ListVersion(WATCHLIST_DATA, found.watchlist().dataAsOf().toString()));
    found.watchlist().matches().stream()
        .filter(match -> match.score() >= minimumScore)
        .forEach(matches::add);
    Optional<BlocklistImport> inForce = blocklist.inForce();
    String version = inForce.map(list -> Long.toString(list.version())).orElse("none");
    lists.add(new ListVersion(BLOCKLIST_NAME, version));
    if (inForce.isPresent() && blocklist.holds(inForce.get().importId(), hash)) {
      matches.add(exact(MatchSource.BLOCKLIST_NAME, BLOCKLIST_NAME, version, "blocklisted"));
    }
    if (found.customer()) {
      matches.add(exact(MatchSource.EXISTING_CUSTOMER, CORE_BANKING, LIVE, "customer"));
    }
    if (hashes.otherOpen(hash, applicationId) > 0) {
      matches.add(exact(MatchSource.OPEN_APPLICATION, APPLICATIONS, LIVE, "application"));
    }
    return new Screening(
        UUID.randomUUID(),
        applicationId,
        commandId,
        clock.instant(),
        policyVersion,
        lists,
        matches);
  }

  private static PossibleMatch exact(
      MatchSource source, String list, String version, String topic) {
    return new PossibleMatch(source, list, version, 1, topic);
  }
}

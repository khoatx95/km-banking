package com.kbi.screening.adapter.out.persistence;

import com.kbi.screening.application.model.PendingImport;
import com.kbi.screening.application.port.out.Blocklist;
import com.kbi.screening.domain.BlocklistImport;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The versions of the blocklist. */
public class JdbcBlocklist implements Blocklist {
  private static final String COLUMNS =
      "select import_id, list_version, proposed_by, approved_by from blocklist_import";

  /**
   * The waiting imports with their numbers of entries. An import older than the list in force can
   * no longer be approved, so it does not wait.
   */
  private static final String PENDING =
      "with in_force as (select import_id, list_version from blocklist_import where approved_by is"
          + " not null order by list_version desc limit 1) select i.import_id, i.list_version,"
          + " i.proposed_by, i.created_at, (select count(*) from blocklist_entry e where"
          + " e.import_id = i.import_id) as entries, (select count(*) from blocklist_entry e where"
          + " e.import_id = i.import_id and not exists (select 1 from blocklist_entry f join"
          + " in_force using (import_id) where f.number_hash = e.number_hash)) as additions,"
          + " (select count(*) from blocklist_entry f join in_force using (import_id) where not"
          + " exists (select 1 from blocklist_entry e where e.import_id = i.import_id and"
          + " e.number_hash = f.number_hash)) as removals from blocklist_import i where"
          + " i.approved_by is null and i.list_version > :after and i.list_version >"
          + " coalesce((select list_version from in_force), 0) order by i.list_version limit"
          + " :limit";

  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcBlocklist(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public BlocklistImport propose(UUID importId, String proposedBy, List<String> numberHashes) {
    long version =
        jdbc.sql(
                "insert into blocklist_import (import_id, proposed_by, created_by, updated_by)"
                    + " values (:import, :person, :person, :person) returning list_version")
            .param("import", importId)
            .param("person", proposedBy)
            .query(Long.class)
            .single();
    jdbc.sql(
            "insert into blocklist_entry (import_id, number_hash) select :import, hash from"
                + " unnest(cast(:hashes as varchar[])) as hash")
        .param("import", importId)
        .param("hashes", array(numberHashes))
        .update();
    return new BlocklistImport(importId, version, proposedBy, null);
  }

  @Override
  public Optional<BlocklistImport> lock(UUID importId) {
    return read(
        jdbc.sql(COLUMNS + " where import_id = :import for update").param("import", importId));
  }

  @Override
  public void approve(UUID importId, String approvedBy) {
    jdbc.sql(
            "update blocklist_import set approved_by = :person, approved_at = now(), updated_at ="
                + " now(), updated_by = :person where import_id = :import")
        .param("person", approvedBy)
        .param("import", importId)
        .update();
  }

  @Override
  public Optional<BlocklistImport> inForce() {
    return read(
        jdbc.sql(COLUMNS + " where approved_by is not null order by list_version desc limit 1"));
  }

  @Override
  public List<PendingImport> pending(long afterVersion, int limit) {
    return jdbc.sql(PENDING)
        .param("after", afterVersion)
        .param("limit", limit)
        .query((row, number) ->
            new PendingImport(
                row.getObject("import_id", UUID.class),
                row.getLong("list_version"),
                row.getString("proposed_by"),
                row.getObject("created_at", OffsetDateTime.class).toInstant(),
                row.getLong("entries"),
                row.getLong("additions"),
                row.getLong("removals")))
        .list();
  }

  @Override
  public boolean holds(UUID importId, String numberHash) {
    return jdbc.sql(
            "select exists (select 1 from blocklist_entry where import_id = :import and"
                + " number_hash = :hash)")
        .param("import", importId)
        .param("hash", numberHash)
        .query(Boolean.class)
        .single();
  }

  @Override
  public boolean holdsExactly(UUID importId, List<String> numberHashes) {
    // A join: a search of the array for each row would take the square of the list's size, too long
    // for a list of 50,000 numbers.
    return jdbc.sql(
            "select count(*) = :size and count(copy.hash) = :size from blocklist_entry e left join"
                + " unnest(cast(:hashes as varchar[])) as copy(hash) on copy.hash = e.number_hash"
                + " where e.import_id = :import")
        .param("size", numberHashes.size())
        .param("hashes", array(numberHashes))
        .param("import", importId)
        .query(Boolean.class)
        .single();
  }

  /** Hexadecimal digits only, so the array literal needs no escaping. */
  private static String array(List<String> hashes) {
    return "{" + String.join(",", hashes) + "}";
  }

  private static Optional<BlocklistImport> read(JdbcClient.StatementSpec query) {
    return query
        .query((row, number) ->
            new BlocklistImport(
                row.getObject("import_id", UUID.class),
                row.getLong("list_version"),
                row.getString("proposed_by"),
                row.getString("approved_by")))
        .optional();
  }
}

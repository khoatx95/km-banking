package com.kbi.screening.adapter.out.persistence;

import com.kbi.screening.application.port.out.Screenings;
import com.kbi.screening.domain.ListVersion;
import com.kbi.screening.domain.MatchSource;
import com.kbi.screening.domain.PossibleMatch;
import com.kbi.screening.domain.Screening;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Screenings in PostgreSQL. */
public class JdbcScreenings implements Screenings {
  private static final String COLUMNS =
      "select screening_id, application_id, command_id, screened_at, policy_version, list_versions"
          + " from screening_check";

  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcScreenings(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void save(Screening screening) {
    jdbc.sql(
            "insert into screening_check (screening_id, application_id, command_id, outcome,"
                + " screened_at, policy_version, list_versions) values (:check, :application,"
                + " :command, :outcome, :checked, :policy, :lists)")
        .param("check", screening.checkId())
        .param("application", screening.applicationId())
        .param("command", screening.commandId())
        .param("outcome", screening.outcome().name())
        .param("checked", Columns.timestamp(screening.checkedAt()))
        .param("policy", screening.policyVersion())
        .param("lists", written(screening.lists()))
        .update();
    int number = 0;
    for (PossibleMatch match : screening.matches()) {
      number++;
      jdbc.sql(
              "insert into possible_match (screening_id, match_number, match_source, list_name,"
                  + " list_version, score, topic) values (:check, :number, :source, :list,"
                  + " :version, :score, :topic)")
          .param("check", screening.checkId())
          .param("number", number)
          .param("source", match.source().name())
          .param("list", match.list())
          .param("version", match.listVersion())
          .param("score", match.score())
          .param("topic", match.topic())
          .update();
    }
  }

  @Override
  public Optional<Screening> answering(UUID applicationId, UUID commandId) {
    return read(
        jdbc.sql(COLUMNS + " where application_id = :application and command_id = :command")
            .param("application", applicationId)
            .param("command", commandId));
  }

  @Override
  public Optional<Screening> find(UUID checkId) {
    return read(jdbc.sql(COLUMNS + " where screening_id = :check").param("check", checkId));
  }

  private Optional<Screening> read(JdbcClient.StatementSpec query) {
    return query
        .query((row, number) ->
            new Screening(
                row.getObject("screening_id", UUID.class),
                row.getObject("application_id", UUID.class),
                row.getObject("command_id", UUID.class),
                row.getTimestamp("screened_at").toInstant(),
                row.getString("policy_version"),
                versions(row.getString("list_versions")),
                List.of()))
        .optional()
        .map(found ->
            new Screening(
                found.checkId(),
                found.applicationId(),
                found.commandId(),
                found.checkedAt(),
                found.policyVersion(),
                found.lists(),
                matches(found.checkId())));
  }

  private List<PossibleMatch> matches(UUID checkId) {
    return jdbc.sql(
            "select match_source, list_name, list_version, score, topic from possible_match where"
                + " screening_id = :check order by match_number")
        .param("check", checkId)
        .query((row, number) ->
            new PossibleMatch(
                MatchSource.valueOf(row.getString("match_source")),
                row.getString("list_name"),
                row.getString("list_version"),
                row.getDouble("score"),
                row.getString("topic")))
        .list();
  }

  /** One line per list: its name, a tab and its version. */
  private static String written(List<ListVersion> lists) {
    return lists.stream()
        .map(list -> list.list() + "\t" + list.version())
        .collect(Collectors.joining("\n"));
  }

  private static List<ListVersion> versions(String written) {
    return Arrays.stream(written.split("\n"))
        .map(line -> line.split("\t", 2))
        .map(parts -> new ListVersion(parts[0], parts[1]))
        .toList();
  }
}

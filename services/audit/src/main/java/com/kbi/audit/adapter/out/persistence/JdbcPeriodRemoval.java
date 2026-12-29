package com.kbi.audit.adapter.out.persistence;

import com.kbi.audit.application.port.out.PeriodRemovalRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Calls the one database function that may remove entries; {@code jdbc} is the retention role. */
public class JdbcPeriodRemoval implements PeriodRemovalRepository {
  private final JdbcClient jdbc;

  /** Creates the jdbc period removal from its collaborators. */
  public JdbcPeriodRemoval(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<YearMonth> removeEndedPeriods(Instant before) {
    return jdbc
        .sql("select * from remove_ended_periods(:before)")
        .param("before", Columns.timestamp(before))
        .query(LocalDate.class)
        .list()
        .stream()
        .map(YearMonth::from)
        .toList();
  }
}

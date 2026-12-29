package com.kbi.audit.adapter.out.persistence;

import com.kbi.audit.application.model.SearchCriteria;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The conditions of one search. Only the given criteria are named, so that each search can use its
 * index; every value is bound, and the SQL text holds only the fixed conditions below.
 */
record SearchQuery(String sql, Map<String, Object> values) {

  static SearchQuery of(SearchCriteria criteria) {
    List<String> conditions = new ArrayList<>();
    Map<String, Object> values = new HashMap<>();
    add(
        conditions,
        values,
        "application_id = :applicationId",
        "applicationId",
        criteria.applicationId());
    add(conditions, values, "actor = :actor", "actor", criteria.actor());
    add(conditions, values, "action_code = :action", "action", criteria.action());
    add(
        conditions,
        values,
        "occurred_at >= :from",
        "from",
        criteria.from() == null ? null : Columns.timestamp(criteria.from()));
    add(
        conditions,
        values,
        "occurred_at < :to",
        "to",
        criteria.to() == null ? null : Columns.timestamp(criteria.to()));
    add(conditions, values, "entry_position < :before", "before", criteria.before());
    values.put("limit", criteria.limit() + 1);
    StringBuilder sql = new StringBuilder(JdbcLedgerHistory.SELECT);
    if (!conditions.isEmpty()) {
      sql.append(" where ").append(String.join(" and ", conditions));
    }
    sql.append(" order by entry_position desc limit :limit");
    return new SearchQuery(sql.toString(), values);
  }

  private static void add(
      List<String> conditions,
      Map<String, Object> values,
      String condition,
      String name,
      @Nullable Object value) {
    if (value != null) {
      conditions.add(condition);
      values.put(name, value);
    }
  }
}

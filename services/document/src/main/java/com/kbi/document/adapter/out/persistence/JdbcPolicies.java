package com.kbi.document.adapter.out.persistence;

import com.kbi.document.application.port.out.Policies;
import com.kbi.document.domain.Terms;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The versions of the terms that the service has run with. */
public class JdbcPolicies implements Policies {
  private final JdbcClient jdbc;

  /** Creates the repository. */
  public JdbcPolicies(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean register(Terms terms) {
    jdbc.sql(
            "insert into policy_version (policy_version, content_hash, approver, approved_at)"
                + " values (:version, :hash, :approver, :approved) on conflict (policy_version) do"
                + " nothing")
        .param("version", terms.version())
        .param("hash", terms.digest())
        .param("approver", terms.approver())
        .param("approved", Columns.timestamp(terms.approvedAt()))
        .update();
    return jdbc.sql("select content_hash from policy_version where policy_version = :version")
        .param("version", terms.version())
        .query(String.class)
        .single()
        .equals(terms.digest());
  }
}

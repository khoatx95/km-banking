package com.kbi.onboarding.adapter.out.persistence;

import com.kbi.onboarding.application.port.out.TermsAcceptances;
import com.kbi.onboarding.domain.Workflow;
import java.time.Instant;
import java.util.Objects;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The acceptances of the terms in PostgreSQL. */
public class JdbcTermsAcceptances implements TermsAcceptances {
  private final JdbcClient jdbc;

  /** Creates the jdbc acceptances from its collaborators. */
  public JdbcTermsAcceptances(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(Workflow workflow, Instant now) {
    var terms = Objects.requireNonNull(workflow.accepted(), "accepted terms");
    jdbc.sql(
            "insert into terms_acceptance (application_id, status_sequence, terms_version,"
                + " terms_digest, accepted_at) values (:id, :sequence, :version, :digest, :now)")
        .param("id", workflow.id())
        .param("sequence", workflow.sequence())
        .param("version", terms.version())
        .param("digest", terms.digest())
        .param("now", Columns.timestamp(now))
        .update();
  }
}

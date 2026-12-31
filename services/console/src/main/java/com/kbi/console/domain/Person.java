package com.kbi.console.domain;

import java.util.Set;

/**
 * A member of staff as Keycloak names them.
 *
 * @param subject the identifier in the realm
 * @param name the name shown on the pages
 * @param roles the roles of this console
 */
public record Person(String subject, String name, Set<Role> roles) {
  /** Keeps an unchangeable copy of the roles. */
  public Person {
    roles = Set.copyOf(roles);
  }

  /**
   * Whether the person may use the pages of the role. audit refuses a token that carries both the
   * auditor and the compliance role, so a person with both has the pages of neither (SAD-004).
   */
  public boolean holds(Role role) {
    boolean apart = role == Role.AUDITOR || role == Role.COMPLIANCE;
    boolean both = roles.contains(Role.AUDITOR) && roles.contains(Role.COMPLIANCE);
    return roles.contains(role) && !(apart && both);
  }
}

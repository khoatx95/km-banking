package com.kbi.console.domain;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/** A role of staff in the realm; the menu follows these (PRD-004 FR-014). */
public enum Role {
  REVIEWER,
  OPERATOR,
  AUDITOR,
  COMPLIANCE,
  SUPPORT;

  /** The name of the role in Keycloak. */
  public String key() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** The roles of this console among the names of a token. */
  public static Set<Role> of(Collection<String> names) {
    Set<Role> roles = EnumSet.noneOf(Role.class);
    for (Role role : values()) {
      if (names.contains(role.key())) {
        roles.add(role);
      }
    }
    return roles;
  }
}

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
}

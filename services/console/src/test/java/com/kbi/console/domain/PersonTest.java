package com.kbi.console.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Which pages the roles of a person open (SAD-004 Roles). */
class PersonTest {
  private static Set<Role> pages(Role... roles) {
    var person = new Person("subject", "name", Set.of(roles));
    return Role.of(Arrays.stream(Role.values()).filter(person::holds).map(Role::key).toList());
  }

  @Test
  void holdsTheRolesOfTheToken() {
    assertThat(pages()).isEmpty();
    assertThat(pages(Role.REVIEWER, Role.OPERATOR))
        .containsExactlyInAnyOrder(Role.REVIEWER, Role.OPERATOR);
    assertThat(pages(Role.AUDITOR)).containsExactly(Role.AUDITOR);
    assertThat(pages(Role.COMPLIANCE, Role.REVIEWER))
        .containsExactlyInAnyOrder(Role.COMPLIANCE, Role.REVIEWER);
  }

  @Test
  void auditorWhoIsAlsoComplianceHasNeitherSet() {
    assertThat(pages(Role.AUDITOR, Role.COMPLIANCE)).isEmpty();
    assertThat(pages(Role.AUDITOR, Role.COMPLIANCE, Role.OPERATOR)).containsExactly(Role.OPERATOR);
  }
}

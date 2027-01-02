package com.kbi.console.adapter.in.web;

import com.kbi.console.application.model.Session;
import com.kbi.console.domain.Person;
import com.kbi.console.domain.Role;

/**
 * The session of the request.
 *
 * @param id the value of the cookie
 * @param session the stored session
 */
public record SignedInSession(String id, Session session) {
  /** The name of the request attribute that holds it. */
  public static final String ATTRIBUTE = "console.session";

  /** Who is signed in. */
  public Person person() {
    return session.person();
  }

  /** What every form of the session carries. */
  public String formToken() {
    return session.formToken();
  }

  /** Whether the menu offers the review pages. */
  public boolean reviewer() {
    return person().holds(Role.REVIEWER);
  }

  /** Whether the menu offers the recovery pages. */
  public boolean operator() {
    return person().holds(Role.OPERATOR);
  }

  /** Whether the menu offers the audit search. */
  public boolean auditor() {
    return person().holds(Role.AUDITOR);
  }

  /** Whether the menu offers the blocklist and the actions on legal holds. */
  public boolean compliance() {
    return person().holds(Role.COMPLIANCE);
  }

  /** Whether the menu offers the page of support. */
  public boolean support() {
    return person().holds(Role.SUPPORT);
  }

  /** Never prints the cookie. */
  @Override
  public String toString() {
    return "SignedInSession[redacted]";
  }
}

package com.kbi.console.application.port.out;

import com.kbi.console.domain.Refusal;

/** What operators watch. */
public interface Signals {
  /** A person signed in. */
  void signedIn();

  /** A sign-in was refused. */
  void signInRefused(Refusal why);

  /** A session ended: by sign-out, or by a limit. */
  void sessionEnded(boolean signedOut);
}

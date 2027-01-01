package com.kbi.console.application.port.out;

import com.kbi.console.application.model.Page;
import com.kbi.console.application.model.Stopped;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The applications that onboarding stopped, called with the token of the operator. */
public interface Recoveries {
  /** The applications that wait, a page at a time. */
  Page<Stopped> stopped(String token, @Nullable String cursor);

  /** Tries the provisioning of the application again. */
  void retry(String token, UUID applicationId);

  /** Gives the application up. */
  void abandon(String token, UUID applicationId);
}

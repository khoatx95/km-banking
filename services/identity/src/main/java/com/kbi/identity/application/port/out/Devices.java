package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.DeviceBinding;
import java.util.Optional;
import java.util.UUID;

/** Device bindings and their challenges. */
public interface Devices {
  /** The binding of the application. */
  Optional<DeviceBinding> binding(UUID applicationId);

  /**
   * Binds the application, unless a binding exists already, also one that another request is
   * writing at this moment.
   *
   * @return whether this call bound it
   */
  boolean bind(DeviceBinding binding);

  /** Ends the issue of step tokens for the application. */
  void disable(UUID applicationId);
}

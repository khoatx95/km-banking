package com.kbi.integration.application.port.out;

import com.kbi.integration.domain.Adapter;

/** The delivered choices about each adapter. */
public interface AdapterSettings {
  /** Whether the feature flag of the adapter is on. */
  boolean enabled(Adapter adapter);

  /** The name of the provider that the adapter uses. */
  String provider(Adapter adapter);
}

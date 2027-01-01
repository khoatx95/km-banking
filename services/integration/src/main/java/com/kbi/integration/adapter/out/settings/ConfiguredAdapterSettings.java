package com.kbi.integration.adapter.out.settings;

import com.kbi.integration.application.port.out.AdapterSettings;
import com.kbi.integration.domain.Adapter;
import java.util.Map;

/** The feature flags and provider choices of the configuration. */
public class ConfiguredAdapterSettings implements AdapterSettings {
  private final Map<String, Boolean> features;
  private final Map<Adapter, String> providers;

  /**
   * Creates the settings.
   *
   * @param features each {@code <adapter>-enabled}; an adapter without one is off
   * @param providers the provider of each adapter
   */
  public ConfiguredAdapterSettings(Map<String, Boolean> features, Map<Adapter, String> providers) {
    this.features = Map.copyOf(features);
    this.providers = Map.copyOf(providers);
  }

  @Override
  public boolean enabled(Adapter adapter) {
    return features.getOrDefault(adapter.id() + "-enabled", false);
  }

  @Override
  public String provider(Adapter adapter) {
    return providers.getOrDefault(adapter, "simulator");
  }
}

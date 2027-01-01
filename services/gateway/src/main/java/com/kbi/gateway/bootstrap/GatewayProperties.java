package com.kbi.gateway.bootstrap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** The routes, limits and time limits of the gateway (SAD-004). */
@Validated
@ConfigurationProperties("gateway")
public record GatewayProperties(
    @NotNull @Valid Upstreams upstreams,
    @DefaultValue @Valid Limits limits,
    @DefaultValue @Valid Calls calls) {

  /**
   * The two routed services.
   *
   * @param app bff, which gets {@code /api/v1}
   * @param console the console, which gets {@code /console}
   * @param sslBundle the certificates that they are trusted with
   */
  public record Upstreams(@NotNull URI app, @NotNull URI console, @Nullable String sslBundle) {}

  /**
   * What one client address may send (PRD-004 FR-003).
   *
   * @param requests how many requests in {@code requestWindow}
   * @param requestWindow the time of that limit
   * @param passwords how many one-time passwords in {@code passwordWindow}
   * @param passwordWindow the time of that limit
   * @param clients how many addresses are kept
   * @param idle after which time without a request an address is removed
   * @param bodyBytes the largest body: a file of 10 MB and what surrounds it
   */
  public record Limits(
      @DefaultValue("100") @Positive int requests,
      @DefaultValue("1m") Duration requestWindow,
      @DefaultValue("10") @Positive int passwords,
      @DefaultValue("60m") Duration passwordWindow,
      @DefaultValue("100000") @Positive int clients,
      @DefaultValue("60m") Duration idle,
      @DefaultValue("10551296") @Positive long bodyBytes) {}

  /**
   * How the routed services are called.
   *
   * @param connectTimeout for a connection
   * @param stepTimeout for a step or a page
   * @param fileTimeout for a file
   * @param fileBytes the length from which a body is a file
   * @param breakerWindow the calls a breaker looks at
   * @param breakerMinimum the calls before it may open
   * @param breakerFailureRate the percentage of failures that opens it
   * @param breakerOpen how long it stays open
   */
  public record Calls(
      @DefaultValue("2s") Duration connectTimeout,
      @DefaultValue("25s") Duration stepTimeout,
      @DefaultValue("65s") Duration fileTimeout,
      @DefaultValue("65536") @Positive long fileBytes,
      @DefaultValue("20") @Positive int breakerWindow,
      @DefaultValue("10") @Positive int breakerMinimum,
      @DefaultValue("50") @Positive float breakerFailureRate,
      @DefaultValue("10s") Duration breakerOpen) {}
}

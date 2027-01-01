package com.kbi.console.application.model;

import java.net.URI;

/**
 * The start of a sign-in.
 *
 * @param address where the browser goes
 * @param state binds the answer to this browser
 */
public record SignInStart(URI address, String state) {}

package com.kbi.bff.domain;

import java.util.regex.Pattern;

/**
 * Which terms apply, as onboarding sends them for signing.
 *
 * @param version their version
 * @param digest the SHA-256 of the text, in hexadecimal
 */
public record TermsReference(String version, String digest) {
  private static final Pattern VERSION_FORM = Pattern.compile("[A-Za-z0-9_.-]{1,40}");
  private static final Pattern DIGEST_FORM = Pattern.compile("[0-9a-f]{64}");

  /** A reference that does not look like one is an error of the owner. */
  public TermsReference {
    if (!VERSION_FORM.matcher(version).matches() || !DIGEST_FORM.matcher(digest).matches()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
  }
}

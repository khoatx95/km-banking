package com.kbi.console.adapter.out.crypto;

import com.kbi.console.application.port.out.Randoms;
import java.security.SecureRandom;
import java.util.Base64;

/** 256-bit values from the random generator of the platform. */
public class SecureRandoms implements Randoms {
  private static final int BYTES = 32;

  private final SecureRandom random = new SecureRandom();

  @Override
  public String token() {
    byte[] bytes = new byte[BYTES];
    random.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }
}

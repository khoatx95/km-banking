package com.kbi.console.application.port.out;

/** Values that nobody can guess. */
public interface Randoms {
  /** 256 random bits as URL-safe text. */
  String token();
}

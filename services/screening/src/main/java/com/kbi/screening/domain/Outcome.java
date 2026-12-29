package com.kbi.screening.domain;

/** The result of a screening. A check that could not be done has no result at all. */
public enum Outcome {
  /** Nothing was found. */
  CLEAR,
  /** Something needs a look; the risk rules decide what follows. */
  HIT
}

package com.kbi.document.application.port.out;

import com.kbi.document.domain.Terms;
import java.util.List;
import java.util.Optional;

/** The approved versions of the terms. */
public interface TermsCatalog {
  /** The version, when it is one of them. */
  Optional<Terms> version(String version);

  /** Every version that the service runs with. */
  List<Terms> all();
}

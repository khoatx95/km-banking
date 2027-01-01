package com.kbi.onboarding.adapter.in.web;

import com.kbi.onboarding.domain.Terms;

record TermsResponse(String version, String digest) {
  static TermsResponse of(Terms terms) {
    return new TermsResponse(terms.version(), terms.digest());
  }
}

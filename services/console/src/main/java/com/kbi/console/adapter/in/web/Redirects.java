package com.kbi.console.adapter.in.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.view.RedirectView;

/** After a change the browser reads the next page with GET, so a reload repeats nothing. */
final class Redirects {
  private Redirects() {}

  static RedirectView to(String path) {
    RedirectView view = new RedirectView(path);
    view.setStatusCode(HttpStatus.SEE_OTHER);
    view.setExposeModelAttributes(false);
    return view;
  }
}

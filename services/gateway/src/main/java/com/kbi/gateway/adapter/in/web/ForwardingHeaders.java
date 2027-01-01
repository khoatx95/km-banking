package com.kbi.gateway.adapter.in.web;

import org.springframework.cloud.gateway.server.mvc.filter.HttpHeadersFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.function.ServerRequest;

/**
 * Tells the routed service where the request came from, as the connection shows it, and passes the
 * content type as the client sent it.
 */
public class ForwardingHeaders implements HttpHeadersFilter.RequestHttpHeadersFilter, Ordered {
  /** After the library has removed the forwarding headers of the client. */
  private static final int ORDER = 100;

  @Override
  public HttpHeaders apply(HttpHeaders input, ServerRequest request) {
    HttpHeaders headers = new HttpHeaders();
    headers.addAll(input);
    var connection = request.servletRequest();
    String type = connection.getHeader(HttpHeaders.CONTENT_TYPE);
    if (type != null) {
      headers.set(HttpHeaders.CONTENT_TYPE, type);
    }
    headers.set("X-Forwarded-For", connection.getRemoteAddr());
    headers.set("X-Forwarded-Proto", connection.getScheme());
    String host = connection.getHeader(HttpHeaders.HOST);
    if (host != null) {
      headers.set("X-Forwarded-Host", host);
    }
    return headers;
  }

  @Override
  public int getOrder() {
    return ORDER;
  }
}

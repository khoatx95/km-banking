package com.kbi.gateway.adapter.in.web;

import com.kbi.gateway.application.model.ExchangeAttributes;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * What the rest of the gateway may see of a request. It hides what a client says about the
 * connection or about a trace: the gateway states the connection itself and starts its own trace
 * (PRD-004 FR-002, SAD-004). Its parameters are those of the query alone, so that nothing reads a
 * form body before it is passed on byte for byte.
 */
public class ConnectionFilter extends OncePerRequestFilter {
  private static final Set<String> HIDDEN =
      Set.of("forwarded", "x-real-ip", "traceparent", "tracestate", "baggage", "b3");
  private static final Set<String> HIDDEN_PREFIXES = Set.of("x-forwarded-", "x-b3-");

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    chain.doFilter(new FromConnection(request), response);
  }

  private static boolean hidden(String header) {
    String name = header.toLowerCase(Locale.ROOT);
    return HIDDEN.contains(name) || HIDDEN_PREFIXES.stream().anyMatch(name::startsWith);
  }

  private static final class FromConnection extends HttpServletRequestWrapper {
    private @Nullable ServletInputStream body;
    private @Nullable Map<String, String[]> query;

    FromConnection(HttpServletRequest request) {
      super(request);
    }

    @Override
    public @Nullable String getParameter(String name) {
      String[] values = getParameterMap().get(name);
      return values == null ? null : values[0];
    }

    @Override
    public String @Nullable [] getParameterValues(String name) {
      String[] values = getParameterMap().get(name);
      return values == null ? null : values.clone();
    }

    @Override
    public Enumeration<String> getParameterNames() {
      return Collections.enumeration(getParameterMap().keySet());
    }

    @Override
    public Map<String, String[]> getParameterMap() {
      Map<String, String[]> known = query;
      if (known == null) {
        known = QueryString.parameters(getQueryString());
        query = known;
      }
      return known;
    }

    @Override
    public @Nullable String getHeader(String name) {
      return hidden(name) ? null : super.getHeader(name);
    }

    @Override
    public Enumeration<String> getHeaders(String name) {
      return hidden(name) ? Collections.emptyEnumeration() : super.getHeaders(name);
    }

    @Override
    public Enumeration<String> getHeaderNames() {
      return Collections.enumeration(
          Collections.list(super.getHeaderNames()).stream().filter(name -> !hidden(name)).toList());
    }

    @Override
    public ServletInputStream getInputStream() throws IOException {
      ServletInputStream known = body;
      if (known == null) {
        known = new Watched(super.getInputStream(), this);
        body = known;
      }
      return known;
    }
  }

  /** Notes that the body could not be read from the client. */
  private static final class Watched extends ServletInputStream {
    private final ServletInputStream body;
    private final HttpServletRequest request;

    Watched(ServletInputStream body, HttpServletRequest request) {
      super();
      this.body = body;
      this.request = request;
    }

    @Override
    public int read() throws IOException {
      try {
        return body.read();
      } catch (IOException failed) {
        throw noted(failed);
      }
    }

    @Override
    public int read(byte[] target, int offset, int length) throws IOException {
      try {
        return body.read(target, offset, length);
      } catch (IOException failed) {
        throw noted(failed);
      }
    }

    private IOException noted(IOException failed) {
      request.setAttribute(ExchangeAttributes.CLIENT_BODY_FAILED, true);
      return failed;
    }

    @Override
    public boolean isFinished() {
      return body.isFinished();
    }

    @Override
    public boolean isReady() {
      return body.isReady();
    }

    @Override
    public void setReadListener(ReadListener listener) {
      body.setReadListener(listener);
    }
  }
}

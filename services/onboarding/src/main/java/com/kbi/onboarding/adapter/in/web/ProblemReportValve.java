package com.kbi.onboarding.adapter.in.web;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.ErrorReportValve;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

/**
 * Answers what the server refuses before any filter, such as headers over its limit, as a problem
 * detail like every other refusal, and not as the server's HTML page.
 */
public final class ProblemReportValve extends ErrorReportValve {
  @Override
  protected void report(Request request, Response response, Throwable failure) {
    HttpStatus status = HttpStatus.resolve(response.getStatus());
    if (status == null
        || !status.isError()
        || response.getContentWritten() > 0
        || !response.setErrorReported()) {
      return;
    }
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.setCharacterEncoding(StandardCharsets.UTF_8);
    try (Writer writer = response.getReporter()) {
      // No writer: nothing can be written any more.
      if (writer != null) {
        writer.write(
            "{\"title\":\""
                + status.getReasonPhrase()
                + "\",\"status\":"
                + status.value()
                + ",\"detail\":\"The request cannot be read.\"}");
        response.finishResponse();
      }
    } catch (IOException gone) {
      // The client left; there is nobody to answer.
      container.getLogger().debug("no answer to a refused request", gone);
    }
  }
}

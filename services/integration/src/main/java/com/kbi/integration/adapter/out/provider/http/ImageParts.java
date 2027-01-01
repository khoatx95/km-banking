package com.kbi.integration.adapter.out.provider.http;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** A multipart body that is produced as it is read, so no image is held as a whole. */
final class ImageParts {
  private ImageParts() {}

  static InputStream of(String boundary, Map<String, Supplier<InputStream>> images) {
    List<InputStream> parts = new ArrayList<>();
    for (var image : images.entrySet()) {
      parts.add(
          text(
              "--"
                  + boundary
                  + "\r\nContent-Disposition: form-data; name=\""
                  + image.getKey()
                  + "\"; filename=\""
                  + image.getKey()
                  + "\"\r\nContent-Type: application/octet-stream\r\n\r\n"));
      parts.add(image.getValue().get());
      parts.add(text("\r\n"));
    }
    parts.add(text("--" + boundary + "--\r\n"));
    return new SequenceInputStream(Collections.enumeration(parts));
  }

  private static InputStream text(String value) {
    return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
  }
}

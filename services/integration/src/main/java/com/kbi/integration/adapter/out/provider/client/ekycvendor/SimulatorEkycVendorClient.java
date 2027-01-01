package com.kbi.integration.adapter.out.provider.client.ekycvendor;

import com.kbi.integration.adapter.out.provider.document.DocumentImages;
import com.kbi.integration.adapter.out.provider.http.ProviderHttp;
import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Faces;
import com.kbi.integration.domain.Failure;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.ProviderFailureException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** The client of the simulated vendor: each image is streamed from the document service to it. */
public class SimulatorEkycVendorClient implements EkycVendorClient {
  private final ProviderHttp http;
  private final DocumentImages images;

  /** Creates the client from the connection of its adapter and the images. */
  public SimulatorEkycVendorClient(ProviderHttp http, DocumentImages images) {
    this.http = http;
    this.images = images;
  }

  @Override
  public Answer<Faces.Text> extractText(
      ProviderCall call, Faces.Image front, Faces.Image back, int attempt) {
    var parts = new LinkedHashMap<String, Supplier<InputStream>>();
    parts.put("front", image(front, attempt));
    parts.put("back", image(back, attempt));
    return http.postImages("extract-text", call, parts, Faces.Text.class);
  }

  @Override
  public Answer<Faces.Score> matchFaces(
      ProviderCall call, Faces.Image portrait, Faces.Image selfie, int attempt) {
    var parts = new LinkedHashMap<String, Supplier<InputStream>>();
    parts.put("portrait", image(portrait, attempt));
    parts.put("selfie", image(selfie, attempt));
    return http.postImages("match-faces", call, parts, Faces.Score.class);
  }

  @Override
  public Answer<Faces.Score> detectAttack(ProviderCall call, Faces.Image selfie, int attempt) {
    return http.postImages(
        "detect-attack", call, Map.of("selfie", image(selfie, attempt)), Faces.Score.class);
  }

  private Supplier<InputStream> image(Faces.Image image, int attempt) {
    if (attempt > image.grants().size()) {
      // Without an unused grant the image cannot be read again.
      throw new ProviderFailureException(Failure.REJECTED);
    }
    String grant = image.grants().get(attempt - 1);
    return () -> images.open(grant);
  }
}

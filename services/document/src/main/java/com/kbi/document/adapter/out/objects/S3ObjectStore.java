package com.kbi.document.adapter.out.objects;

import com.kbi.document.application.port.out.ObjectStore;
import com.kbi.document.domain.Refusal;
import com.kbi.document.domain.RefusedException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.util.function.Supplier;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

/** Whole objects in one bucket of an S3-compatible store. */
public class S3ObjectStore implements ObjectStore {
  private final S3Client client;
  private final CircuitBreaker breaker;
  private final String bucket;

  /** Creates the object store from its collaborators. */
  public S3ObjectStore(S3Client client, CircuitBreaker breaker, String bucket) {
    this.client = client;
    this.breaker = breaker;
    this.bucket = bucket;
  }

  @Override
  public void put(String key, byte[] content) {
    guarded(() ->
        client.putObject(
            request -> request.bucket(bucket).key(key), RequestBody.fromBytes(content)));
  }

  @Override
  public byte[] get(String key) {
    return guarded(
        () -> client.getObjectAsBytes(request -> request.bucket(bucket).key(key)).asByteArray());
  }

  @Override
  public void delete(String key) {
    guarded(() -> client.deleteObject(request -> request.bucket(bucket).key(key)));
  }

  private <T> T guarded(Supplier<T> call) {
    try {
      return breaker.executeSupplier(call);
    } catch (SdkException | CallNotPermittedException failed) {
      throw new RefusedException(Refusal.UNAVAILABLE, failed);
    }
  }
}

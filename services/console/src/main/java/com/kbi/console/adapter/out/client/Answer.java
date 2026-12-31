package com.kbi.console.adapter.out.client;

/** What an upstream answered. */
final class Answer {
  private final int status;
  private final String contentType;
  private final byte[] body;

  Answer(int status, String contentType, byte[] body) {
    this.status = status;
    this.contentType = contentType;
    this.body = body.clone();
  }

  int status() {
    return status;
  }

  boolean success() {
    return status / 100 == 2;
  }

  String contentType() {
    return contentType;
  }

  byte[] body() {
    return body.clone();
  }
}

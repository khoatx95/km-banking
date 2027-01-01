package com.kbi.console;

import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/** The real database, started once for all integration tests. */
final class Containers {
  static final String POSTGRES_IMAGE =
      "postgres:17-alpine@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73";

  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(
              DockerImageName.parse(POSTGRES_IMAGE).asCompatibleSubstituteFor("postgres"))
          .withDatabaseName("console")
          .withUsername("console")
          .withPassword("owner-password")
          .withCopyFileToContainer(
              MountableFile.forClasspathResource("roles.sql"),
              "/docker-entrypoint-initdb.d/roles.sql");

  static {
    POSTGRES.start();
  }

  private Containers() {}
}

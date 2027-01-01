# Kafka Connect with the Debezium PostgreSQL connector (DEC-019 Q3). The build context holds the
# connector plugin that scripts/platform_local.py downloads and verifies (config/tools/tools.json).
FROM apache/kafka:4.4.0@sha256:833b867a9585a141da455dc2b57431c65cbccb27f11c91f694444cca9f777e0f
COPY --chown=root:root debezium-connector-postgres/ /opt/connect-plugins/debezium-connector-postgres/
USER appuser
ENTRYPOINT ["/bin/sh", "-c", "export KAFKA_HEAP_OPTS='-Xms256m -Xmx640m'; exec /opt/kafka/bin/connect-distributed.sh /config/worker.properties"]

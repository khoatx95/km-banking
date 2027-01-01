package com.kbi.gateway;

import com.networknt.schema.Error;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.config.YamlMapFactoryBean;
import org.springframework.core.io.FileSystemResource;
import tools.jackson.databind.json.JsonMapper;

/** Checks a document against a schema of the published contract. */
final class Contracts {
  static final JsonMapper JSON = JsonMapper.builder().build();

  private Contracts() {}

  static List<Error> problems(String schema, String document) {
    YamlMapFactoryBean yaml = new YamlMapFactoryBean();
    yaml.setResources(new FileSystemResource("api/openapi.yaml"));
    Object components = yaml.getObject().get("components");
    String root =
        JSON.writeValueAsString(
            Map.of("$ref", "#/components/schemas/" + schema, "components", components));
    return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
        .getSchema(root)
        .validate(JSON.readTree(document));
  }
}

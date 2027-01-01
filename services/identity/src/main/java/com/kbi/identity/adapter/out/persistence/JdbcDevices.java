package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.domain.DeviceBinding;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Device bindings in PostgreSQL. */
public class JdbcDevices implements Devices {
  private final JdbcClient jdbc;

  /** Creates the devices from their collaborators. */
  public JdbcDevices(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<DeviceBinding> binding(UUID applicationId) {
    return jdbc.sql(
            "select subject_id, device_key, disabled from device_binding where application_id ="
                + " :application")
        .param("application", applicationId)
        .query((row, number) ->
            new DeviceBinding(
                applicationId,
                row.getObject("subject_id", UUID.class),
                row.getString("device_key"),
                row.getBoolean("disabled")))
        .optional();
  }

  @Override
  public boolean bind(DeviceBinding binding) {
    return jdbc.sql(
                "insert into device_binding (application_id, subject_id, device_key) values"
                    + " (:application, :subject, :key) on conflict (application_id) do nothing")
            .param("application", binding.applicationId())
            .param("subject", binding.subjectId())
            .param("key", binding.deviceKey())
            .update()
        == 1;
  }

  @Override
  public void disable(UUID applicationId) {
    jdbc.sql(
            "update device_binding set disabled = true, updated_at = now() where application_id ="
                + " :application")
        .param("application", applicationId)
        .update();
  }
}

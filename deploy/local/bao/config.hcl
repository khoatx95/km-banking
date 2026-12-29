# OpenBao of the local stack (DEC-020): Raft storage, TLS with the local certificate authority, and
# auto-unseal with a key that delivery keeps in the macOS Keychain. Self-initialization creates only
# the provisioner that scripts/platform_local.py uses; no root token is kept.
ui = false

storage "raft" {
  path    = "/openbao/file"
  node_id = "bao-1"
}

listener "tcp" {
  address       = "0.0.0.0:8200"
  tls_cert_file = "/openbao/config/tls.crt"
  tls_key_file  = "/openbao/config/tls.key"
}

api_addr     = "https://bao:8200"
cluster_addr = "https://bao:8201"

seal "static" {
  current_key_id = "local-1"
  current_key    = "env://BAO_STATIC_KEY"
}

initialize "provisioner" {
  request "policy" {
    operation = "update"
    path      = "sys/policies/acl/provisioner"
    data = {
      policy = <<EOT
path "sys/mounts" { capabilities = ["read"] }
path "sys/mounts/transit" { capabilities = ["create", "update", "read"] }
path "sys/auth" { capabilities = ["read"] }
path "sys/policies/acl/*" { capabilities = ["create", "update", "read"] }
path "auth/approle/role/*" { capabilities = ["create", "update", "read"] }
path "transit/keys/*" { capabilities = ["create", "update", "read"] }
EOT
    }
  }
  request "approle" {
    operation = "update"
    path      = "sys/auth/approle"
    data      = { type = "approle" }
  }
  request "role" {
    operation = "update"
    path      = "auth/approle/role/provisioner"
    data      = { token_policies = ["provisioner"], token_ttl = "5m", token_max_ttl = "10m" }
  }
  request "role-id" {
    operation = "update"
    path      = "auth/approle/role/provisioner/role-id"
    data      = { role_id = "provisioner" }
  }
  request "secret-id" {
    operation = "update"
    path      = "auth/approle/role/provisioner/custom-secret-id"
    data = {
      secret_id = { eval_type = "string", eval_source = "env", env_var = "BAO_PROVISIONER_SECRET_ID" }
    }
  }
}

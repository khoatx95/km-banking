"""A deployed service's object storage: its bucket, its backup and its restore.

Used by scripts/deliver-local.py, backup.py, restore-drill.py and test-deployed.py.

An object is written once and later only deleted, never changed. So a backup copies each object once,
as a file named by its SHA-256 digest, and a manifest of "<key> <digest>" lines records what one
backup holds. A manifest carries the name of the database dump taken just before it. The newest
manifests are kept, as many as the dumps, and a file no kept manifest names is removed: content that
expired leaves the backups after that many backups. A service whose backups expire by age keeps every
manifest until it is that old instead (deliver-local.py expire).

Everything runs in one-off containers of the store's image, over the S3 API with curl, so the same
steps work against any S3-compatible service. A store with "tls" is reached over HTTPS and its
certificate checked against the authority in its certificate volume. Credentials reach a container as environment variables
and curl as a file, never as command-line arguments.
"""
import re

MANIFESTS_KEPT = 5
# A key names two kinds of thing by their IDs, such as applications/<id>/files/<id>: nothing else
# can reach the shell that reads it.
ENTRY = re.compile(r"^[a-z]+/[0-9a-f-]{36}/[a-z]+/[0-9a-f-]{36} [0-9a-f]{64}$")
MANIFEST_NAME = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._-]*\.manifest$")

# curl signs each request; the credentials stay in a file only this container has.
CLIENT = r"""set -eu
umask 077
printf 'user = "%s:%s"\n' "$STORE_ACCESS_KEY" "$STORE_SECRET_KEY" > /tmp/curlrc
trust=''
if [ -f /certs/ca.pem ]; then trust='--cacert /certs/ca.pem'; fi
s3() { curl -sS --fail -K /tmp/curlrc --aws-sigv4 aws:amz:us-east-1:s3 $trust --connect-timeout 5 --max-time 600 "$@"; }
unsigned='x-amz-content-sha256: UNSIGNED-PAYLOAD'
"""


class ObjectStorageError(Exception):
    pass


def manifest_name(dump):
    """The manifest that belongs to a database dump."""
    name = dump.removesuffix(".gpg").removesuffix(".dump") + ".manifest"
    if not MANIFEST_NAME.match(name):
        raise ObjectStorageError(f"unexpected backup name: {dump!r}")
    return name


def entries(listing):
    """The "<key> <digest>" lines of a listing; anything else is refused, as it reaches a shell."""
    lines = [line for line in listing.splitlines() if line.strip()]
    for line in lines:
        if not ENTRY.match(line):
            raise ObjectStorageError(f"unexpected object entry: {line!r}")
    return lines


def credentials(env, objects):
    return {"STORE_ACCESS_KEY": env[objects["accessKey"]], "STORE_SECRET_KEY": env[objects["secretKey"]]}


def url(objects):
    """The bucket's address on the store's network."""
    scheme = "https" if objects.get("tls") else "http"
    return f"{scheme}://{objects['container']}:{objects['port']}/{objects['bucket']}"


def container(objects, network, volume, script, read_only=False, certs=None):
    """A one-off container of the store's image with the backups volume; stdin reaches the script.
    `certs` names the certificate volume of a store that serves TLS."""
    trusted = ["-v", f"{certs}:/certs:ro"] if certs else []
    return ["docker", "run", "--rm", "-i", "--network", network, "-e", "STORE_ACCESS_KEY",
            "-e", "STORE_SECRET_KEY", "-v", f"{volume}:/backups{':ro' if read_only else ''}", *trusted,
            "--entrypoint", "sh", objects["image"], "-c", script]


def bucket_script(objects):
    """Creates the bucket inside the store's own container; an existing one is left as it is."""
    bucket = objects["bucket"]
    return (f"echo 's3.bucket.list' | weed shell -master=127.0.0.1:9333 | grep -qw '{bucket}' || "
            f"echo 's3.bucket.create -name {bucket}' | weed shell -master=127.0.0.1:9333 | grep -q 'created bucket'")


def backup_script(objects, manifest, keep=MANIFESTS_KEPT):
    """Copies the objects listed on stdin into the backups volume and writes their manifest. With `keep`,
    only that many manifests stay; without it they leave by age (deliver-local.py expire)."""
    base = url(objects)
    return CLIENT + f"""mkdir -p /backups/objects
part=/backups/{manifest}.part
: > "$part"
copied=0
listed=0
while read -r key sha; do
  [ -n "$key" ] || continue
  file=/backups/objects/$sha
  if [ ! -f "$file" ]; then
    s3 -H "$unsigned" -o "$file.part" "{base}/$key"
    if ! echo "$sha  $file.part" | sha256sum -c - >/dev/null 2>&1; then
      rm -f "$file.part"
      echo "error|objects|$key does not match its digest"
      exit 4
    fi
    mv "$file.part" "$file"
    copied=$((copied + 1))
  fi
  echo "$key $sha" >> "$part"
  listed=$((listed + 1))
done
mv "$part" /backups/{manifest}
{f"ls -1 /backups/*.manifest | sort -r | tail -n +{keep + 1} | xargs -r rm --" if keep else ""}
cat /backups/*.manifest | awk '{{print $2}}' | sort -u > /tmp/wanted
for file in /backups/objects/*; do
  [ -f "$file" ] || continue
  grep -qx "${{file##*/}}" /tmp/wanted || rm -- "$file"
done
echo "objects|copied|$copied"
echo "objects|listed|$listed"
"""


def restore_steps(url, manifest):
    """Uploads every object of a manifest and reads each back against its digest."""
    return f"""if [ ! -f /backups/{manifest} ]; then echo "error|objects|no manifest {manifest}"; exit 3; fi
while read -r key sha; do
  s3 -H "x-amz-content-sha256: $sha" -T "/backups/objects/$sha" -o /dev/null "{url}/$key"
  read_back=$(s3 -H "$unsigned" "{url}/$key" | sha256sum | cut -d' ' -f1)
  if [ "$read_back" != "$sha" ]; then echo "error|objects|$key does not match its digest"; exit 4; fi
  echo "object|$key|$sha"
done < /backups/{manifest}
"""


def restore_script(objects, manifest):
    """Restores a manifest's objects into the running store (the operator's restore)."""
    return CLIENT + restore_steps(url(objects), manifest)


def drill_script(objects, manifest):
    """Restores a manifest's objects into an empty store of its own, started inside this container,
    so a drill touches no running store."""
    bucket, port = objects["bucket"], objects["port"]
    identities = ('{"identities":[{"name":"drill","credentials":[{"accessKey":"%s","secretKey":"%s"}],'
                  f'"actions":["Read:{bucket}","Write:{bucket}","List:{bucket}"]}}]}}')
    return CLIENT + f"""printf '{identities}' "$STORE_ACCESS_KEY" "$STORE_SECRET_KEY" > /tmp/s3.json
mkdir -p /tmp/store
weed server -dir=/tmp/store -ip=127.0.0.1 -master.telemetry=false -s3 -s3.port={port} \\
  -s3.port.iceberg=0 -s3.config=/tmp/s3.json > /tmp/store.log 2>&1 &
tries=0
until echo 's3.bucket.create -name {bucket}' | weed shell -master=127.0.0.1:9333 2>/dev/null | grep -q 'created bucket' \\
    && curl -s --fail -o /dev/null http://127.0.0.1:{port}/healthz; do
  tries=$((tries + 1))
  if [ "$tries" -ge 60 ]; then echo "error|objects|the empty store did not start"; exit 3; fi
  sleep 1
done
""" + restore_steps(f"http://127.0.0.1:{port}/{bucket}", manifest)


def outcome(result):
    """The reason a script failed, from its error line or its output."""
    for line in result.stdout.splitlines():
        if line.startswith("error|objects|"):
            return line.split("|", 2)[2]
    return (result.stderr or result.stdout).strip()[-600:]


def backup(sh, env, objects, network, volume, listing, dump, keep=MANIFESTS_KEPT, certs=None):
    """Backs up the listed objects beside a database dump; returns the manifest's name."""
    manifest = manifest_name(dump)
    lines = "".join(f"{line}\n" for line in entries(listing))
    result = sh.run(container(objects, network, volume, backup_script(objects, manifest, keep), certs=certs),
                    env=credentials(env, objects), input=lines, check=False)
    if result.returncode != 0:
        raise ObjectStorageError(f"the object backup failed: {outcome(result)}")
    return manifest


def restore(sh, env, objects, network, volume, manifest, certs=None):
    """Restores one manifest into the running store; returns the number of objects."""
    if not MANIFEST_NAME.match(manifest):
        raise ObjectStorageError(f"unexpected manifest name: {manifest!r}")
    script = restore_script(objects, manifest)
    result = sh.run(container(objects, network, volume, script, read_only=True, certs=certs),
                    env=credentials(env, objects), check=False)
    if result.returncode != 0:
        raise ObjectStorageError(f"the object restore failed: {outcome(result)}")
    return sum(1 for line in result.stdout.splitlines() if line.startswith("object|"))


def drill(sh, objects, volume, manifest):
    """Restores one manifest into an empty store without any network; returns {key: digest}, or
    raises with what failed."""
    if not MANIFEST_NAME.match(manifest):
        raise ObjectStorageError(f"unexpected manifest name: {manifest!r}")
    # Credentials of the throwaway store only: it has no network and ends with the container.
    throwaway = {"STORE_ACCESS_KEY": "drill", "STORE_SECRET_KEY": "drill"}
    result = sh.run(container(objects, "none", volume, drill_script(objects, manifest), read_only=True),
                    env=throwaway, check=False)
    if result.returncode != 0:
        raise ObjectStorageError(f"the object restore failed: {outcome(result)}")
    return {parts[1]: parts[2] for parts in (line.split("|") for line in result.stdout.splitlines())
            if len(parts) == 3 and parts[0] == "object"}

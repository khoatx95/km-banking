// The phone of the test client (PRD-004 FR-019): a device key and a software passkey authenticator.
// Both keys live in memory only and end with the process.
import { createHash, generateKeyPairSync, randomBytes, sign } from "node:crypto";

const head = (major, value) => {
  if (value < 24) return Buffer.from([(major << 5) | value]);
  if (value < 256) return Buffer.from([(major << 5) | 24, value]);
  const bytes = Buffer.alloc(3);
  bytes[0] = (major << 5) | 25;
  bytes.writeUInt16BE(value, 1);
  return bytes;
};

/** The CBOR (RFC 8949) of the few shapes a passkey registration needs. */
export function cbor(value) {
  if (Number.isInteger(value)) return value < 0 ? head(1, -1 - value) : head(0, value);
  if (Buffer.isBuffer(value)) return Buffer.concat([head(2, value.length), value]);
  if (typeof value === "string") {
    const text = Buffer.from(value, "utf8");
    return Buffer.concat([head(3, text.length), text]);
  }
  if (value instanceof Map) {
    const entries = [...value].flatMap(([key, item]) => [cbor(key), cbor(item)]);
    return Buffer.concat([head(5, value.size), ...entries]);
  }
  throw new TypeError("not a shape of a passkey registration");
}

export class Phone {
  #device = generateKeyPairSync("ec", { namedCurve: "P-256" });
  #passkey = generateKeyPairSync("ec", { namedCurve: "P-256" });
  #credentialId = randomBytes(32);

  /** The public device key, as the app sends it when it starts an application. */
  get deviceKey() {
    return this.#device.publicKey.export({ type: "spki", format: "der" }).toString("base64");
  }

  /** The signature of the device key over the bytes of a challenge. */
  sign(challenge) {
    return sign("sha256", Buffer.from(challenge, "base64url"), this.#device.privateKey).toString("base64");
  }

  /** The registration response of the authenticator, with user verification ("none" attestation). */
  register(challenge, rpId, origin) {
    const client = Buffer.from(JSON.stringify({ type: "webauthn.create", challenge, origin }), "utf8");
    const { x, y } = this.#passkey.publicKey.export({ format: "jwk" });
    // COSE key: EC2, ES256, curve P-256.
    const key = cbor(new Map([[1, 2], [3, -7], [-1, 1],
      [-2, Buffer.from(x, "base64url")], [-3, Buffer.from(y, "base64url")]]));
    const length = Buffer.alloc(2);
    length.writeUInt16BE(this.#credentialId.length);
    const authenticatorData = Buffer.concat([
      createHash("sha256").update(rpId).digest(),
      // Flags: user present, user verified, attested credential data included; then the counter.
      Buffer.from([0x45, 0, 0, 0, 0]),
      Buffer.alloc(16),
      length,
      this.#credentialId,
      key,
    ]);
    const attestation = cbor(new Map([["fmt", "none"], ["attStmt", new Map()], ["authData", authenticatorData]]));
    const id = this.#credentialId.toString("base64url");
    return {
      id,
      rawId: id,
      type: "public-key",
      clientExtensionResults: {},
      response: {
        clientDataJSON: client.toString("base64url"),
        attestationObject: attestation.toString("base64url"),
      },
    };
  }

  /** The authentication response of the authenticator, with user verification. */
  assert(challenge, rpId, origin) {
    const client = Buffer.from(JSON.stringify({ type: "webauthn.get", challenge, origin }), "utf8");
    // Flags: user present and verified; then a counter that stays 0, as a synced passkey reports it.
    const authenticatorData = Buffer.concat([
      createHash("sha256").update(rpId).digest(),
      Buffer.from([0x05, 0, 0, 0, 0]),
    ]);
    const signed = Buffer.concat([authenticatorData, createHash("sha256").update(client).digest()]);
    const id = this.#credentialId.toString("base64url");
    return {
      id,
      rawId: id,
      type: "public-key",
      clientExtensionResults: {},
      response: {
        clientDataJSON: client.toString("base64url"),
        authenticatorData: authenticatorData.toString("base64url"),
        signature: sign("sha256", signed, this.#passkey.privateKey).toString("base64url"),
      },
    };
  }
}

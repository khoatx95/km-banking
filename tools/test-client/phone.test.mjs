import assert from "node:assert/strict";
import { createHash, createPublicKey, verify } from "node:crypto";
import { test } from "node:test";
import { captures, image, person, phoneNumber } from "./captures.mjs";
import { cbor, Phone } from "./phone.mjs";

test("CBOR follows the examples of RFC 8949", () => {
  assert.equal(cbor(10).toString("hex"), "0a");
  assert.equal(cbor(500).toString("hex"), "1901f4");
  assert.equal(cbor(-7).toString("hex"), "26");
  assert.equal(cbor("fmt").toString("hex"), "63666d74");
  assert.equal(cbor(new Map([[1, 2], [3, 4]])).toString("hex"), "a201020304");
});

test("a signature over a challenge holds under the device key", () => {
  const phone = new Phone();
  const challenge = Buffer.alloc(32, 7).toString("base64url");
  const key = createPublicKey({ key: Buffer.from(phone.deviceKey, "base64"), type: "spki", format: "der" });
  assert.ok(verify("sha256", Buffer.alloc(32, 7), key, Buffer.from(phone.sign(challenge), "base64")));
});

test("the registration names the challenge and the origin", () => {
  const answer = new Phone().register("abc", "localhost", "https://localhost");
  const client = JSON.parse(Buffer.from(answer.response.clientDataJSON, "base64url"));
  assert.deepEqual(client, { type: "webauthn.create", challenge: "abc", origin: "https://localhost" });
});

test("captures are synthetic files with the identity number of the chip on the card", () => {
  const someone = person();
  const files = new Map(captures(someone).map(([kind, , file]) => [kind, file]));
  assert.deepEqual([...files.keys()], ["ID_FRONT", "ID_BACK", "SELFIE", "PORTRAIT", "CHIP"]);
  assert.ok(files.get("ID_FRONT").includes(`KBI-OCR:${someone.identityNumber}`));
  const chip = JSON.parse(files.get("CHIP"));
  const group = (number) => Buffer.from(chip.dataGroups[number], "base64");
  assert.equal(JSON.parse(group(13)).identityNumber, someone.identityNumber);
  assert.deepEqual(group(2), files.get("PORTRAIT"));
  const signed = JSON.parse(Buffer.from(chip.securityObject, "base64"));
  assert.equal(signed.dataGroups[13], createHash("sha256").update(group(13)).digest("hex"));
  assert.equal(image("x").subarray(0, 4).toString("latin1"), "\x89PNG");
});

test("no phone number comes twice in one run", () => {
  // Drawn at random alone, so many numbers would hold some twelve repeated ones.
  assert.equal(new Set(Array.from({ length: 5000 }, phoneNumber)).size, 5000);
});

test("numbers avoid the endings for which the simulator refuses", () => {
  for (let run = 0; run < 100; run++) {
    assert.match(phoneNumber(), /^\+8490[0-9]{6}5$/);
    assert.match(person().identityNumber, /^[0-9]{11}1$/);
    assert.match(person().documentNumber, /^[0-9]{8}1$/);
  }
});

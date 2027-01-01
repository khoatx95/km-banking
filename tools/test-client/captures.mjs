// Synthetic captures of an identity card and a face: no picture of any person. The provider
// simulator reads the identity number of the card from the marker in the image, as optical
// character recognition would.
import { randomBytes, randomInt } from "node:crypto";
import { crc32, deflateSync } from "node:zlib";

const chunk = (type, data) => {
  const body = Buffer.concat([Buffer.from(type, "latin1"), data]);
  const frame = Buffer.alloc(8);
  frame.writeUInt32BE(data.length, 0);
  frame.writeUInt32BE(crc32(body), 4);
  return Buffer.concat([frame.subarray(0, 4), body, frame.subarray(4)]);
};

/** A small grey PNG that carries the marker as a text chunk. */
export function image(marker) {
  const side = 64;
  const header = Buffer.alloc(13);
  header.writeUInt32BE(side, 0);
  header.writeUInt32BE(side, 4);
  header[8] = 8; // bit depth; colour type 0 is grey
  const rows = Buffer.alloc((side + 1) * side, 0x80);
  for (let row = 0; row < side; row++) rows[row * (side + 1)] = 0;
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk("IHDR", header),
    chunk("tEXt", Buffer.from(`Comment\0${marker}`, "latin1")),
    chunk("IDAT", deflateSync(rows)),
    chunk("IEND", Buffer.alloc(0)),
  ]);
}

const digits = (count) => String(randomInt(0, 10 ** count)).padStart(count, "0");

/** A new synthetic person. The simulator refuses numbers that end in 000, so none does. */
export function person(today = new Date()) {
  const expiry = new Date(today);
  expiry.setUTCFullYear(expiry.getUTCFullYear() + 5);
  return {
    // The name and birth date that the simulated population database answers with.
    fullName: "NGUYEN VAN TEST",
    dateOfBirth: "1990-01-01",
    // Some ten million numbers: a repeated one is a duplicate, which screening sends to review, and
    // the load test makes 1,000 persons.
    identityNumber: `${String(randomInt(1, 97)).padStart(3, "0")}090${digits(5)}1`,
    // Digits only: integration accepts 9 to 12 of them.
    documentNumber: `${digits(8)}1`,
    sex: "M",
    nationality: "VNM",
    permanentAddress: "1 Test Street, Test City",
    dateOfExpiry: expiry.toISOString().slice(0, 10),
  };
}

const numbers = new Set();

/**
 * A new phone number of the test range. The simulator gives other answers for the endings 0, 9 and
 * 111. No number comes twice in one run: a phone reads the codes sent to its number, so two phones
 * with one number would read each other's.
 */
export function phoneNumber() {
  let number;
  do number = `+8490${digits(6)}5`;
  while (numbers.has(number));
  numbers.add(number);
  return number;
}

/** The five files of a capture, by the kind the service knows them by. */
export function captures(someone) {
  const card = image(`KBI-OCR:${someone.identityNumber}`);
  const face = image("KBI-FACE");
  const chip = { ...someone, securityObject: randomBytes(256).toString("base64") };
  return [
    ["ID_FRONT", "image/png", card],
    ["ID_BACK", "image/png", card],
    ["SELFIE", "image/png", face],
    ["PORTRAIT", "image/png", face],
    ["CHIP", "application/json", Buffer.from(JSON.stringify(chip), "utf8")],
  ];
}

// An ID or a version in a request that acts as proof says who decides whether it counts, for how long
// and how often (DEC-044): `x-proof: {owner, lifetime, use}`. It stands on the property of a phone
// verification, a challenge, a text version or a digest. Given a request body schema.
"use strict";

const PROOF = /^(verificationId|challengeId|textVersion|digest)$|(VerificationId|ChallengeId)$/;
const LIFETIME = /^(current|P(?=\d|T\d)(\d+D)?(T(?=\d)(\d+H)?(\d+M)?(\d+S)?)?)$/;
const USES = ["once", "repeatable"];

function problem(proof) {
  if (!proof || typeof proof !== "object") return "must declare x-proof: {owner, lifetime, use}";
  if (!String(proof.owner || "").trim()) return "x-proof needs the owner, the service that decides whether it counts";
  if (!LIFETIME.test(String(proof.lifetime))) return "x-proof needs a lifetime: an ISO 8601 duration, or current";
  if (!USES.includes(proof.use)) return `x-proof needs a use: ${USES.join(" or ")}`;
  return null;
}

module.exports = function kbiProof(schema, _options, context) {
  const results = [];
  const seen = new Set();
  function walk(node, path) {
    if (!node || typeof node !== "object" || seen.has(node)) return;
    seen.add(node);
    for (const [name, property] of Object.entries(node.properties || {})) {
      const at = [...path, "properties", name];
      const found = PROOF.test(name) ? problem(property && property["x-proof"]) : null;
      if (found) results.push({ message: `${name} acts as proof: ${found}.`, path: at });
      walk(property, at);
    }
    walk(node.items, [...path, "items"]);
    for (const key of ["allOf", "anyOf", "oneOf"]) {
      (node[key] || []).forEach((part, index) => walk(part, [...path, key, index]));
    }
  }
  walk(schema, context.path);
  return results;
};

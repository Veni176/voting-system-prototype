// Browser-side ElGamal, BallotEncoding, Schnorr PoK, Shamir/DLEQ, and Verifiable Shuffle math.
// Every formula and byte layout matches the Java implementation in votingsystem.crypto and BoardHash.

export function mod(a, m) {
  const r = a % m;
  return r >= 0n ? r : r + m;
}

export function modPow(base, exp, modulus) {
  if (modulus === 1n) return 0n;
  let result = 1n;
  let b = mod(base, modulus);
  let e = exp;
  while (e > 0n) {
    if ((e & 1n) === 1n) result = (result * b) % modulus;
    b = (b * b) % modulus;
    e >>= 1n;
  }
  return result;
}

export function modInverse(a, m) {
  let t = 0n, newT = 1n;
  let r = m, newR = mod(a, m);
  while (newR !== 0n) {
    const q = r / newR;
    [t, newT] = [newT, t - q * newT];
    [r, newR] = [newR, r - q * newR];
  }
  if (r > 1n) throw new Error("Not invertible");
  return t < 0n ? t + m : t;
}

export function bytesToHex(bytes) {
  let out = "";
  for (let i = 0; i < bytes.length; i++) {
    out += bytes[i].toString(16).padStart(2, "0");
  }
  return out;
}

export function hexToBytes(hex) {
  if (hex.length % 2 !== 0) hex = "0" + hex;
  const out = new Uint8Array(hex.length / 2);
  for (let i = 0; i < out.length; i++) {
    out[i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }
  return out;
}

export function bytesToBigInt(bytes) {
  return bytes.length === 0 ? 0n : BigInt("0x" + bytesToHex(bytes));
}

export function base64ToBytes(b64) {
  const bin = atob(b64);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return bytes;
}

export function bytesToBase64(bytes) {
  let bin = "";
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin);
}

export async function sha256Bytes(input) {
  const data = typeof input === "string" ? new TextEncoder().encode(input) : input;
  const digest = await crypto.subtle.digest("SHA-256", data);
  return new Uint8Array(digest);
}

export async function sha256Hex(input) {
  return bytesToHex(await sha256Bytes(input));
}

export function parseGroup(groupParamsJson) {
  const obj = typeof groupParamsJson === "string" ? JSON.parse(groupParamsJson) : groupParamsJson;
  if (!obj || !obj.p || !obj.q || !obj.g) return null;
  return {
    p: BigInt("0x" + obj.p),
    q: BigInt("0x" + obj.q),
    g: BigInt("0x" + obj.g),
  };
}

export function isSubgroupElement(group, x) {
  return x >= 1n && x < group.p && modPow(x, group.q, group.p) === 1n;
}

export function randomScalar(q) {
  const byteLen = Math.ceil(q.toString(16).length / 2);
  const buf = new Uint8Array(byteLen);
  const bitMask = (1 << (q.toString(2).length % 8 || 8)) - 1;
  while (true) {
    crypto.getRandomValues(buf);
    buf[0] &= bitMask;
    const v = bytesToBigInt(buf);
    if (v > 0n && v < q) return v;
  }
}

export function randomTracker() {
  const buf = new Uint8Array(12);
  crypto.getRandomValues(buf);
  return bytesToHex(buf);
}

export async function hashToScalar(q, domain, ...parts) {
  const text = [domain, ...parts].join("|");
  const digest = await sha256Bytes(text);
  return bytesToBigInt(digest) % q;
}

export function encodeBallot(group, trackerHex, candidateCode) {
  if (!/^[0-9a-f]{24}$/.test(trackerHex)) throw new Error("Invalid tracker");
  if (candidateCode <= 0) throw new Error("Invalid candidate code");
  const buf = new Uint8Array(16);
  buf[0] = 0x56; // 'V'
  buf[1] = 0x53; // 'S'
  buf[2] = (candidateCode >>> 8) & 0xff;
  buf[3] = candidateCode & 0xff;
  buf.set(hexToBytes(trackerHex), 4);
  const M = bytesToBigInt(buf);
  if (M >= group.q) throw new Error("Plaintext exceeds q");
  return (M * M) % group.p;
}

export function decodeBallot(group, m) {
  if (!isSubgroupElement(group, m)) return { validFormat: false, candidateCode: -1, tracker: "invalid" };
  const exp = (group.p + 1n) >> 2n;
  const r = modPow(m, exp, group.p);
  const M = r < group.q ? r : group.p - r;
  const hex = M.toString(16);
  if (hex.length > 32) return { validFormat: false, candidateCode: -1, tracker: "invalid" };
  const buf = hexToBytes(hex.padStart(32, "0"));
  if (buf[0] !== 0x56 || buf[1] !== 0x53) {
    return { validFormat: false, candidateCode: -1, tracker: "invalid" };
  }
  const code = (buf[2] << 8) | buf[3];
  const tracker = bytesToHex(buf.slice(4, 16));
  return { validFormat: code > 0, candidateCode: code, tracker };
}

export async function encryptBallot(group, publicKeyHex, contestId, trackerHex, candidateCode) {
  const y = BigInt("0x" + publicKeyHex);
  const r = randomScalar(group.q);
  const m = encodeBallot(group, trackerHex, candidateCode);
  const c1 = modPow(group.g, r, group.p);
  const c2 = (m * modPow(y, r, group.p)) % group.p;

  // Schnorr plaintext-knowledge proof bound to (contestId, c1, c2)
  const w = randomScalar(group.q);
  const a = modPow(group.g, w, group.p);
  const e = await hashToScalar(group.q, "voting-system:pok:v1",
    contestId, c1.toString(16), c2.toString(16), a.toString(16));
  const z = (w + e * r) % group.q;

  const json = `{"v":1,"c1":"${c1.toString(16)}","c2":"${c2.toString(16)}","pok":{"a":"${a.toString(16)}","z":"${z.toString(16)}"}}`;
  const bytes = new TextEncoder().encode(json);
  const receiptHash = await sha256Hex(bytes);
  return {
    json,
    bytes,
    base64: bytesToBase64(bytes),
    receiptHash,
    randomnessHex: r.toString(16),
    tracker: trackerHex,
    candidateCode
  };
}

export async function verifyBallotPok(group, contestId, ctObj) {
  const c1 = BigInt("0x" + ctObj.c1);
  const c2 = BigInt("0x" + ctObj.c2);
  if (!isSubgroupElement(group, c1) || !isSubgroupElement(group, c2)) return false;
  if (!ctObj.pok) return false;
  const a = BigInt("0x" + ctObj.pok.a);
  const z = BigInt("0x" + ctObj.pok.z);
  if (!isSubgroupElement(group, a) || z < 0n || z >= group.q) return false;
  const e = await hashToScalar(group.q, "voting-system:pok:v1",
    contestId, c1.toString(16), c2.toString(16), a.toString(16));
  const lhs = modPow(group.g, z, group.p);
  const rhs = (a * modPow(c1, e, group.p)) % group.p;
  return lhs === rhs;
}

export async function deriveGenerators(group, contestId, count) {
  const gens = [];
  for (let i = 0; i < count; i++) {
    let attempt = 0;
    while (true) {
      const digest = await sha256Bytes(`voting-system:gen:v1|${contestId}|${i}|${attempt}`);
      const h = (bytesToBigInt(digest) % (group.p - 2n)) + 2n;
      const sq = (h * h) % group.p;
      if (sq > 1n && sq !== group.g && !gens.includes(sq)) {
        gens.push(sq);
        break;
      }
      attempt++;
    }
  }
  return gens;
}

export async function verifyShuffleProof(group, publicKeyHex, contestId, stageNo, inputs, outputs, proof) {
  const n = inputs.length;
  if (outputs.length !== n || proof.n !== n) return false;
  if (n === 0) return true;

  const p = group.p, q = group.q, g = group.g;
  const y = BigInt("0x" + publicKeyHex);
  const gens = await deriveGenerators(group, contestId, n + 1);
  const g1 = gens[0];
  const h = gens.slice(1);

  const parseList = (arr) => arr.map(s => BigInt("0x" + s));
  const cCommit = parseList(proof.cCommit);
  const uCommit = parseList(proof.uCommit);
  const bCommit = parseList(proof.bCommit);
  const tU = parseList(proof.tU);
  const tB = parseList(proof.tB);
  const zD = parseList(proof.zD);
  const zT = parseList(proof.zT);
  const zBeta = parseList(proof.zBeta);
  const tSum = BigInt("0x" + proof.tSum);
  const tFinal = BigInt("0x" + proof.tFinal);
  const tC = BigInt("0x" + proof.tC);
  const tC1 = BigInt("0x" + proof.tC1);
  const tC2 = BigInt("0x" + proof.tC2);
  const zRSum = BigInt("0x" + proof.zRSum);
  const zFinal = BigInt("0x" + proof.zFinal);
  const zR = BigInt("0x" + proof.zR);
  const zS = BigInt("0x" + proof.zS);

  const ctxParts = [contestId, String(stageNo), y.toString(16)];
  for (const ct of inputs) ctxParts.push(`${ct.c1.toString(16)}:${ct.c2.toString(16)}`);
  for (const ct of outputs) ctxParts.push(`${ct.c1.toString(16)}:${ct.c2.toString(16)}`);
  for (const c of cCommit) ctxParts.push(c.toString(16));
  const baseCtx = ctxParts.join("|");

  const u = [];
  for (let j = 0; j < n; j++) {
    u.push(await hashToScalar(q, "voting-system:shuffle-u:v1", baseCtx, String(j)));
  }
  const joinHex = (arr) => arr.map(v => v.toString(16)).join(",");
  const x = await hashToScalar(q, "voting-system:shuffle-x:v1", baseCtx, joinHex(uCommit));
  const e = await hashToScalar(q, "voting-system:shuffle-e:v1",
    baseCtx, joinHex(uCommit), x.toString(16), joinHex(bCommit), joinHex(tU), joinHex(tB),
    tSum.toString(16), tFinal.toString(16), tC.toString(16), tC1.toString(16), tC2.toString(16));

  const g1NegX = modPow(g1, mod(-x, q), p);
  let prevB = g1;
  for (let k = 0; k < n; k++) {
    const uTilde = (uCommit[k] * g1NegX) % p;
    const lhsU = (modPow(g, zT[k], p) * modPow(g1, zD[k], p)) % p;
    const rhsU = (tU[k] * modPow(uTilde, e, p)) % p;
    if (lhsU !== rhsU) return false;

    const lhsB = (modPow(prevB, zD[k], p) * modPow(g, zBeta[k], p)) % p;
    const rhsB = (tB[k] * modPow(bCommit[k], e, p)) % p;
    if (lhsB !== rhsB) return false;
    prevB = bCommit[k];
  }

  let prodU = 1n, prodH = 1n, hU = 1n, c1U = 1n, c2U = 1n, prodC = 1n;
  for (let j = 0; j < n; j++) {
    prodU = (prodU * mod(u[j] - x, q)) % q;
    prodH = (prodH * h[j]) % p;
    hU = (hU * modPow(h[j], u[j], p)) % p;
    c1U = (c1U * modPow(inputs[j].c1, u[j], p)) % p;
    c2U = (c2U * modPow(inputs[j].c2, u[j], p)) % p;
    prodC = (prodC * cCommit[j]) % p;
  }

  const bFinalTilde = (bCommit[n - 1] * modPow(g1, mod(-prodU, q), p)) % p;
  if (modPow(g, zFinal, p) !== (tFinal * modPow(bFinalTilde, e, p)) % p) return false;

  const cProdRatio = (prodC * modInverse(prodH, p)) % p;
  if (modPow(g, zRSum, p) !== (tSum * modPow(cProdRatio, e, p)) % p) return false;

  const ex = (e * x) % q;
  let lhsC = modPow(g, mod(-zR, q), p);
  let lhsC1 = modPow(g, mod(-zS, q), p);
  let lhsC2 = modPow(y, mod(-zS, q), p);
  for (let k = 0; k < n; k++) {
    const zUHat = (zD[k] + ex) % q;
    lhsC = (lhsC * modPow(cCommit[k], zUHat, p)) % p;
    lhsC1 = (lhsC1 * modPow(outputs[k].c1, zUHat, p)) % p;
    lhsC2 = (lhsC2 * modPow(outputs[k].c2, zUHat, p)) % p;
  }
  if (lhsC !== (tC * modPow(hU, e, p)) % p) return false;
  if (lhsC1 !== (tC1 * modPow(c1U, e, p)) % p) return false;
  if (lhsC2 !== (tC2 * modPow(c2U, e, p)) % p) return false;
  return true;
}

export async function verifyDecryptionShare(group, contestId, expectedPubShareHex, ciphertexts, proof) {
  if (proof.items.length !== ciphertexts.length) return false;
  if (expectedPubShareHex && proof.publicShare !== expectedPubShareHex) return false;
  const pub = BigInt("0x" + proof.publicShare);
  if (!isSubgroupElement(group, pub)) return false;

  for (let j = 0; j < ciphertexts.length; j++) {
    const c1 = ciphertexts[j].c1;
    const it = proof.items[j];
    const d = BigInt("0x" + it.d);
    const a1 = BigInt("0x" + it.a1);
    const a2 = BigInt("0x" + it.a2);
    const z = BigInt("0x" + it.z);
    if (!isSubgroupElement(group, d) || !isSubgroupElement(group, a1) || !isSubgroupElement(group, a2)) return false;
    if (z < 0n || z >= group.q) return false;
    const e = await hashToScalar(group.q, "voting-system:dleq:v1",
      contestId, String(proof.trusteeIdx), String(j),
      pub.toString(16), c1.toString(16), d.toString(16), a1.toString(16), a2.toString(16));
    if (modPow(group.g, z, group.p) !== (a1 * modPow(pub, e, group.p)) % group.p) return false;
    if (modPow(c1, z, group.p) !== (a2 * modPow(d, e, group.p)) % group.p) return false;
  }
  return true;
}

export function combineAndDecrypt(group, ciphertexts, shares) {
  const indices = shares.map(s => s.trusteeIdx);
  const lambdas = new Map();
  for (const i of indices) {
    let num = 1n, den = 1n;
    const xi = BigInt(i);
    for (const m of indices) {
      if (m === i) continue;
      const xm = BigInt(m);
      num = mod(num * (-xm), group.q);
      den = mod(den * (xi - xm), group.q);
    }
    lambdas.set(i, mod(num * modInverse(den, group.q), group.q));
  }

  return ciphertexts.map((ct, j) => {
    let combined = 1n;
    for (const share of shares) {
      const d = BigInt("0x" + share.items[j].d);
      combined = (combined * modPow(d, lambdas.get(share.trusteeIdx), group.p)) % group.p;
    }
    const m = (ct.c2 * modInverse(combined, group.p)) % group.p;
    return decodeBallot(group, m);
  });
}

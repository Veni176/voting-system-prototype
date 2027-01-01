import {
  base64ToBytes,
  combineAndDecrypt,
  parseGroup,
  sha256Hex,
  verifyDecryptionShare,
  verifyShuffleProof
} from "./crypto.js";

/**
 * Runs an independent, end-to-end cryptographic verification of one contest
 * using only the read APIs of PublicBoardController (for now these need an
 * admin login, and no page uses this module yet). Check names and details are in Bulgarian.
 */
export async function verifyContest(election, contest, logFn) {
  const checks = [];
  const log = (name, ok, detail) => {
    checks.push({ name, ok, detail });
    if (logFn) logFn({ name, ok, detail });
  };

  // 1. Key fingerprint & contest genesis hash
  const computedFp = await sha256Hex(election.publicKey);
  log("Отпечатък на ключа на изборите",
    computedFp === election.keyFingerprint,
    computedFp === election.keyFingerprint
      ? `SHA-256(публичния ключ) съвпада: ${computedFp.slice(0, 16)}…`
      : `Очакван ${election.keyFingerprint}, получен ${computedFp}`);

  const computedGenesis = await sha256Hex(`${election.keyFingerprint}:${contest.id}`);
  log("Начален хеш на избора",
    computedGenesis === contest.genesisHash,
    computedGenesis === contest.genesisHash
      ? `Началният хеш съвпада: ${computedGenesis.slice(0, 16)}…`
      : `Очакван ${contest.genesisHash}, получен ${computedGenesis}`);

  // 2. Load entire bulletin board and verify hash chain
  const head = await fetchJson(`/api/board/${contest.id}/head`);
  const allEntries = [];
  let from = 1;
  while (true) {
    const page = await fetchJson(`/api/board/${contest.id}?from=${from}&limit=200`);
    allEntries.push(...page.entries);
    if (allEntries.length >= page.total || page.entries.length === 0) break;
    from = page.entries[page.entries.length - 1].seq + 1;
  }

  let prev = contest.genesisHash;
  let chainOk = allEntries.length === head.seq;
  let chainDetail = `Проверени ${allEntries.length} записа на таблото от началото до последния.`;
  for (let i = 0; i < allEntries.length; i++) {
    const e = allEntries[i];
    const expectedSeq = i + 1;
    const ctBytes = base64ToBytes(e.ciphertextBase64);
    const receipt = await sha256Hex(ctBytes);
    const entryHash = await sha256Hex(`${prev}|${expectedSeq}|${receipt}`);
    if (e.seq !== expectedSeq || e.prevHash !== prev || e.receiptHash !== receipt || e.entryHash !== entryHash) {
      chainOk = false;
      chainDetail = `Прекъсната връзка при запис №${e.seq}`;
      break;
    }
    prev = entryHash;
  }
  if (chainOk && prev !== head.hash) {
    chainOk = false;
    chainDetail = `Последният изчислен хеш ${prev} не съвпада с публикувания ${head.hash}`;
  }
  log("Хеш-верига на публичното табло", chainOk, chainDetail);

  const group = parseGroup(election.groupParams);

  // 3. Exclusions & mix_input_hash
  const excl = await fetchJson(`/api/contests/${contest.id}/exclusions`);
  const excludedSet = new Set(excl.excludedSeqs);
  const mixInputs = allEntries.filter(e => !excludedSet.has(e.seq));

  if (head.mixInputHash) {
    const mixStr = `voting-system:mix-input:v1|${contest.id}|${mixInputs.length}`
      + mixInputs.map(e => `|${e.seq}:${e.receiptHash}`).join("");
    const computedMixInput = await sha256Hex(mixStr);
    log("Хеш на входа за смесване (таблото без гласувалите лично)",
      computedMixInput === head.mixInputHash,
      `${mixInputs.length} приети, ${excludedSet.size} изключени (гласували лично) → ${computedMixInput.slice(0, 16)}…`);
  } else {
    log("Хеш на входа за смесване", true, "Изборът още не е замразен.");
  }

  // 4. Verifiable shuffle proofs
  const mix = await fetchJson(`/api/contests/${contest.id}/mix`);
  const parseCt = (json) => {
    const o = JSON.parse(json);
    return { c1: BigInt("0x" + o.c1), c2: BigInt("0x" + o.c2) };
  };
  const canonicalNoPokBytes = (ct) =>
    new TextEncoder().encode(`{"v":1,"c1":"${ct.c1.toString(16)}","c2":"${ct.c2.toString(16)}"}`);

  let currentCts = mixInputs.map(e => parseCt(new TextDecoder().decode(base64ToBytes(e.ciphertextBase64))));
  let expectedInputHash = head.mixInputHash;
  if (mix.stages.length === 0) {
    log("Етапи на смесване и доказателства", true, "Още няма публикувани етапи на смесване.");
  } else if (group) {
    let allStagesOk = true;
    for (const stage of mix.stages) {
      const stageCts = stage.itemsJson.map(parseCt);
      const receipts = [];
      for (const ct of stageCts) receipts.push(await sha256Hex(canonicalNoPokBytes(ct)));
      const outHash = await sha256Hex(`voting-system:mix-stage:v1|${contest.id}|${stageCts.length}`
        + receipts.map(r => `|${r}`).join(""));
      const proof = JSON.parse(stage.proofJson);
      const zkpOk = await verifyShuffleProof(group, election.publicKey, contest.id, stage.stageNo, currentCts, stageCts, proof);
      if (stage.inputHash !== expectedInputHash || stage.outputHash !== outHash || !zkpOk) {
        allStagesOk = false;
        log(`Етап на смесване ${stage.stageNo} (${stage.trustee})`, false,
          "Хеш-веригата или доказателството за разбъркване НЕ е валидно!");
        break;
      }
      log(`Етап на смесване ${stage.stageNo} (${stage.trustee})`, true,
        `Доказателството за разбъркване е валидно (${stageCts.length} шифрирани бюлетини).`);
      currentCts = stageCts;
      expectedInputHash = outHash;
    }
    if (!allStagesOk) return checks;
  }

  // 5. Threshold decryption DLEQ proofs & register recount
  const reg = await fetchJson(`/api/register/${contest.id}`);
  const tally = await fetchJson(`/api/tally/${contest.id}`);
  if (mix.decryptionShares.length > 0 && group) {
    const keyMap = new Map((mix.ceremony?.trusteeKeys || []).map(k => [k.trusteeIdx, k.publicShare]));
    const parsedShares = [];
    let dleqOk = true;
    for (const ds of mix.decryptionShares) {
      const p = JSON.parse(ds.proofJson);
      const ok = await verifyDecryptionShare(group, contest.id, keyMap.get(ds.trusteeIdx), currentCts, p);
      if (!ok) {
        dleqOk = false;
        log(`Дял за дешифриране №${ds.trusteeIdx} (${ds.trustee})`, false,
          "Доказателството Chaum–Pedersen НЕ е валидно!");
      } else {
        parsedShares.push(p);
      }
    }
    if (dleqOk) {
      log("Доказателства за праговото дешифриране", true,
        `Потвърдени дялове на пазители на ключа: ${parsedShares.length}.`);
      const threshold = mix.ceremony ? mix.ceremony.threshold : 1;
      if (parsedShares.length >= threshold && reg.length > 0) {
        const decoded = combineAndDecrypt(group, currentCts, parsedShares.slice(0, threshold));
        let regMatch = decoded.length === reg.length;
        for (let i = 0; i < decoded.length && regMatch; i++) {
          if (decoded[i].tracker !== reg[i].tracker || decoded[i].candidateCode !== reg[i].candidateCode) {
            regMatch = false;
          }
        }
        log("Дешифрирането съвпада с публикувания регистър", regMatch,
          regMatch
            ? `Всички ${reg.length} дешифрирани бюлетини съвпадат с регистъра ред по ред.`
            : "Дешифрирането НЕ съвпада с регистъра!");
      }
    }
  }

  // 6. Recount VALID rows in register vs tally
  if (reg.length > 0 || tally.status === "TALLIED") {
    const counts = new Map();
    for (const r of reg) {
      if (r.status === "VALID") counts.set(r.candidateCode, (counts.get(r.candidateCode) || 0) + 1);
    }
    const tallyOk = tally.candidates.every(c => (counts.get(c.code) || 0) === c.votes);
    log("Повторно преброяване от публичния регистър", tallyOk,
      tallyOk
        ? `Гласовете на всички кандидати съвпадат с действителните редове в регистъра (${tally.totalValid} действителни).`
        : "Резултатите НЕ съвпадат с регистъра!");
  }

  return checks;
}

async function fetchJson(url) {
  const res = await fetch(url);
  if (!res.ok) throw new Error(`${url} → грешка HTTP ${res.status}`);
  return res.json();
}

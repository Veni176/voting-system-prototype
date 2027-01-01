// The voter's page: the elections running in their area, and voting in one.
//
// The ballot code is shown once, right after the vote is saved. It lives only
// in this page's memory: going back to the list, reloading or leaving the page
// removes it, and the server never shows it again.
//
// The code is "<receipt hash>-<tracker>". The hash finds the encrypted ballot on
// the bulletin board; the tracker is sealed inside the ballot and, after the
// count, shows in the register next to the candidate it was counted for. The
// server never sees the tracker until the voter checks it (register.html).

import { $, api, esc, showMsg, fmtDateTime, eidSign, validEgn, CARD_KEY } from "./api.js";
import { parseGroup, randomTracker, encryptBallot } from "./crypto.js";

const msg = $("#msg");
let ballot = null;          // GET /api/ballot
let voted = new Set();      // contest ids this voter already voted in

// ------------------------------------------------------------------ start

async function load() {
  try {
    ballot = await api("GET", "/api/ballot");
    const status = await api("GET", "/api/vote/status");
    voted = new Set(status.filter((s) => s.voted).map((s) => s.contestId));
  } catch (e) {
    if (e.status === 401) return goToLogin();
    return showMsg(msg, e.message);
  }
  $("#who").textContent = ballot.voterName || "";
  route();
}

function goToLogin() {
  sessionStorage.removeItem(CARD_KEY);
  location.replace("/");
}

$("#logout").addEventListener("click", async () => {
  try { await api("POST", "/api/auth/logout"); } catch { /* the session ends anyway */ }
  goToLogin();
});

// #e=<electionId> shows one election; no hash shows the list.
window.addEventListener("hashchange", route);

function route() {
  showMsg(msg, "");
  const id = new URLSearchParams(location.hash.slice(1)).get("e");
  const election = id && ballot.elections.find((e) => e.electionId === id);
  if (election) showElection(election);
  else showList();
  window.scrollTo(0, 0);
}

// ------------------------------------------------------------------ list

function showList() {
  $("#election-view").classList.add("hidden");
  $("#list-view").classList.remove("hidden");
  $("#area").textContent = ballot.districtName ? "Вашият район: " + ballot.districtName : "";
  const list = $("#elections");
  if (!ballot.elections.length) {
    list.innerHTML = `<li class="card empty">В момента няма текущи избори за вашия район.</li>`;
    return;
  }
  list.innerHTML = ballot.elections.map((e) => {
    const done = e.contests.every((c) => voted.has(c.id));
    return `<li><a class="list-item" href="#e=${esc(e.electionId)}">
      <span>
        <span class="title">${esc(e.electionName)}</span><br>
        <span class="muted small">До ${esc(fmtDateTime(e.closesAt))}</span>
      </span>
      <span>${done ? '<span class="badge open">Гласувахте</span>' : ""} <span class="chev">›</span></span>
    </a></li>`;
  }).join("");
}

// ------------------------------------------------------------------ one election

function showElection(e) {
  $("#list-view").classList.add("hidden");
  $("#election-view").classList.remove("hidden");
  $("#e-name").textContent = e.electionName;
  $("#e-closes").textContent = "Гласуването приключва на " + fmtDateTime(e.closesAt);
  const box = $("#contests");
  box.innerHTML = "";
  for (const c of e.contests) box.appendChild(contestCard(e, c));
}

function contestCard(election, contest) {
  const card = document.createElement("section");
  card.className = "card";
  const title = election.contests.length > 1 || contest.name !== election.electionName
    ? `<h2>${esc(contest.name)}</h2>` : "";

  if (voted.has(contest.id)) {
    card.innerHTML = `${title}<div class="msg ok">Вече сте гласували в този избор.</div>`;
    return card;
  }

  card.innerHTML = `
    ${title}
    <p class="muted">Изберете един кандидат.</p>
    <div class="candidates" role="radiogroup">
      ${contest.candidates.map((k) => `
        <label class="candidate">
          <input type="radio" name="c-${esc(contest.id)}" value="${k.code}">
          <span class="code">${k.code}</span>
          <span>${esc(k.label)}</span>
        </label>`).join("")}
    </div>
    <form class="confirm-box hidden" novalidate>
      <p>Избрахте: <strong class="choice"></strong></p>
      <div class="field egn-field hidden">
        <label>ЕГН</label>
        <input class="egn" type="text" inputmode="numeric" maxlength="10" autocomplete="off">
        <div class="hint">ЕГН от вашата eID карта</div>
      </div>
      <div class="field">
        <label>ПИН код на eID картата</label>
        <input class="pin pin-input" type="password" inputmode="numeric" maxlength="8" autocomplete="off">
        <div class="hint">С ПИН кода подписвате бюлетината си с eID картата.</div>
      </div>
      <div class="msg error hidden" role="alert"></div>
      <button type="submit">Гласувай</button>
    </form>
    <div class="receipt-slot"></div>`;

  const form = $("form", card);
  const formMsg = $(".msg", form);
  const pin = $(".pin", form);
  const egnField = $(".egn-field", form);
  // The card ЕГН is remembered from login; in a new tab it has to be typed again.
  if (!sessionStorage.getItem(CARD_KEY)) egnField.classList.remove("hidden");

  let chosen = null;
  card.querySelectorAll(".candidate").forEach((row) => {
    $("input", row).addEventListener("change", () => {
      card.querySelectorAll(".candidate").forEach((r) => r.classList.toggle("selected", r === row));
      chosen = contest.candidates.find((k) => String(k.code) === $("input", row).value);
      $(".choice", form).textContent = `${chosen.code}. ${chosen.label}`;
      form.classList.remove("hidden");
      showMsg(formMsg, "");
      pin.focus();
    });
  });

  form.addEventListener("submit", async (ev) => {
    ev.preventDefault();
    const egn = sessionStorage.getItem(CARD_KEY) || $(".egn", form).value.trim();
    if (!chosen) return;
    if (!validEgn(egn)) return showMsg(formMsg, "Въведете валидно ЕГН (10 цифри).");
    if (!/^\d{4,8}$/.test(pin.value.trim())) return showMsg(formMsg, "ПИН кодът трябва да е от 4 до 8 цифри.");

    const button = $("button", form);
    button.disabled = true;
    button.textContent = "Записване…";
    showMsg(formMsg, "");
    try {
      const ballotCode = await castVote(election, contest, chosen.code, egn, pin.value.trim());
      if (!sessionStorage.getItem(CARD_KEY)) sessionStorage.setItem(CARD_KEY, egn);
      voted.add(contest.id);
      card.querySelector(".candidates").remove();
      card.querySelector("p.muted").remove();
      form.remove();
      $(".receipt-slot", card).replaceWith(receiptBox(ballotCode));
    } catch (e) {
      if (e.status === 401 && e.serverMessage === "Not logged in") return goToLogin();
      showMsg(formMsg, e.message);
      pin.value = "";
      button.disabled = false;
      button.textContent = "Гласувай";
    }
  });
  return card;
}

/** Encrypts the choice in the browser, has the eID sign it, and sends it. Returns the ballot code. */
async function castVote(election, contest, candidateCode, egn, pin) {
  const group = parseGroup(election.groupParams);
  const tracker = randomTracker();
  const enc = await encryptBallot(group, election.publicKey, contest.id, tracker, candidateCode);
  const prepared = await api("POST", "/api/vote/prepare", { contestId: contest.id, ciphertextHash: enc.receiptHash });
  const signed = await eidSign(egn, pin, prepared.payload);
  const receipt = await api("POST", "/api/vote/cast", {
    contestId: contest.id,
    issuer: "qes",
    ciphertext: enc.base64,
    nonce: prepared.nonce,
    signature: signed.signature,
    certificateChain: signed.certificateChain,
  });
  return receipt.receiptHash + "-" + tracker;
}

function receiptBox(hash) {
  const box = document.createElement("div");
  box.className = "receipt";
  box.innerHTML = `
    <strong>Гласът ви е записан.</strong>
    <p style="margin:8px 0 0">Код за проверка на бюлетината:</p>
    <code class="hash">${esc(hash)}</code>
    <button type="button" class="secondary copy">Копирай кода</button>
    <p class="small" style="margin:12px 0 0">
      Запазете кода на сигурно място сега. След като напуснете тази страница,
      той няма да може да бъде показан отново. С него в
      <a href="/register.html" target="_blank">Регистъра</a> можете да проверите, че бюлетината ви е получена
      и след преброяването — за кого е отчетен гласът ви.
    </p>`;
  $(".copy", box).addEventListener("click", async (ev) => {
    try {
      await navigator.clipboard.writeText(hash);
      ev.target.textContent = "Копирано ✓";
    } catch {
      // No clipboard access: select the text so it can be copied by hand.
      const range = document.createRange();
      range.selectNodeContents($(".hash", box));
      getSelection().removeAllRanges();
      getSelection().addRange(range);
      ev.target.textContent = "Натиснете Ctrl+C";
    }
  });
  return box;
}

load();

// The voter's registry page: check a ballot with its code, and see the
// results of the elections in the voter's own area.

import { $, api, esc, showMsg, fmtDateTime, CARD_KEY } from "./api.js";

const msg = $("#msg");
const pct = new Intl.NumberFormat("bg-BG", { style: "percent", maximumFractionDigits: 1 });

function goToLogin() {
  sessionStorage.removeItem(CARD_KEY);
  location.replace("/");
}

$("#logout").addEventListener("click", async () => {
  try { await api("POST", "/api/auth/logout"); } catch { /* the session ends anyway */ }
  goToLogin();
});

// ------------------------------------------------------------------ ballot check

$("#check-form").addEventListener("submit", async (ev) => {
  ev.preventDefault();
  const out = $("#check-result");
  const code = $("#code").value.replace(/\s/g, "").toLowerCase();
  if (!/^[0-9a-f]{64}-?[0-9a-f]{24}$/.test(code)) {
    out.innerHTML = `<div class="msg error">Невалиден код. Кодът е от две части, разделени с тире — копирайте го целия.</div>`;
    return;
  }
  out.innerHTML = `<p class="muted">Проверка…</p>`;
  try {
    // Deliberately outside /api, so the login cookie isn't sent. The code itself can still
    // lead to the voter until the voter links are deleted (see docs/anonymity.md).
    out.innerHTML = checkResult(await api("GET", "/public/ballot/" + encodeURIComponent(code)));
  } catch (e) {
    out.innerHTML = `<div class="msg error">${e.status === 404
      ? "Няма бюлетина с този код. Проверете дали сте копирали целия код."
      : esc(e.message)}</div>`;
  }
});

function checkResult(r) {
  const head = `<div class="check-head">
      <strong>${esc(r.electionName)}</strong><br>
      <span class="muted small">${esc(r.contestName)} · ${esc(r.districtName)}</span>
    </div>`;
  const steps = [step(true, `Бюлетината ви е получена и е записана в публичния регистър под № ${r.boardSeq}, без промени.`)];

  if (r.excluded) {
    steps.push(step(false, "Онлайн гласът ви не е преброен, защото сте гласували и лично в избирателна секция. " +
      "Личният глас е с предимство и е отчетен там."));
  } else if (!r.counted) {
    steps.push(step(null, r.electionStatus === "OPEN"
      ? "Изборът още тече. След като приключи и гласовете бъдат преброени, тук ще видите за кого е отчетен гласът ви."
      : "Гласовете се смесват и преброяват. Проверете отново след малко."));
  } else if (r.countedAs && r.countedAs.status === "VALID") {
    steps.push(step(true, `Гласът ви е преброен за: <strong>${r.countedAs.candidateCode}. ${esc(r.countedAs.candidateLabel)}</strong>`));
  } else if (r.countedAs) {
    steps.push(step(false, "Бюлетината ви е преброена като недействителна. Ако не сте я развалили, сигнализирайте за нарушение."));
  } else if (r.linksPurged) {
    steps.push(step(null, "Бюлетината не е сред преброените гласове. Ако сте гласували и лично в секция, " +
      "онлайн гласът ви не се брои. Ако не сте, проверете дали сте копирали целия код."));
  } else {
    steps.push(step(false, "Изборът е преброен, но кодът не съвпада с нито един преброен глас. " +
      "Проверете дали сте копирали целия код. Ако е точен, сигнализирайте за нарушение."));
  }
  return `<div class="check-box">${head}<ul class="steps">${steps.join("")}</ul></div>`;
}

/** ok: true (done), false (problem) or null (not yet). */
function step(ok, html) {
  const [cls, icon] = ok === true ? ["ok", "✓"] : ok === false ? ["bad", "✗"] : ["wait", "…"];
  return `<li class="${cls}"><span class="icon">${icon}</span><span>${html}</span></li>`;
}

// ------------------------------------------------------------------ results

async function loadResults() {
  let ballot, elections;
  try {
    [ballot, elections] = await Promise.all([api("GET", "/api/ballot"), api("GET", "/api/my/elections")]);
  } catch (e) {
    if (e.status === 401) return goToLogin();
    return showMsg(msg, e.message);
  }
  $("#who").textContent = ballot.voterName || "";
  const box = $("#results");
  if (!elections.length) {
    box.innerHTML = `<div class="card empty">Все още няма приключили избори във вашия район (${esc(ballot.districtName)}).</div>`;
    return;
  }
  const parts = await Promise.all(elections.map(async (e) => {
    if (e.status !== "TALLIED") {
      return `<div class="card"><h3>${esc(e.name)}</h3>
        <p class="muted">Приключи на ${esc(fmtDateTime(e.closesAt))}. Гласовете се преброяват — резултатите ще се появят тук.</p></div>`;
    }
    const r = await api("GET", "/api/my/register?electionId=" + encodeURIComponent(e.id));
    return `<div class="card">
      <h3>${esc(e.name)}</h3>
      <p class="muted small">Приключи на ${esc(fmtDateTime(e.closesAt))}</p>
      ${r.results.map(contestResult).join("")}
    </div>`;
  }));
  box.innerHTML = parts.join("");
}

function contestResult(c) {
  const max = Math.max(1, ...c.candidates.map((k) => k.votes));
  return `<h4 style="margin:16px 0 6px">${esc(c.contestName)}</h4>
    <table class="results">
      <thead><tr><th class="num" style="width:50px">№</th><th>Кандидат</th><th style="width:40%"></th>
        <th class="num">Гласове</th><th class="num">%</th></tr></thead>
      <tbody>${c.candidates.map((k, i) => `<tr${i === 0 && k.votes > 0 ? ' class="winner"' : ""}>
        <td class="num">${k.code}</td><td>${esc(k.label)}</td>
        <td><div class="bar"><span style="width:${(k.votes / max) * 100}%"></span></div></td>
        <td class="num">${k.votes}</td>
        <td class="num">${c.validCount ? pct.format(k.votes / c.validCount) : "–"}</td>
      </tr>`).join("")}</tbody>
    </table>
    <p class="muted small" style="margin:8px 0 0">Действителни гласове: ${c.validCount}${
      c.invalidCount ? ` · недействителни: ${c.invalidCount}` : ""}</p>`;
}

loadResults();

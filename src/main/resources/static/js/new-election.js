// "Нови избори" on the Добавяне page: type, areas, start and end, candidates.
// The server creates one contest per area for each contest the type has
// (e.g. local elections: mayor + council in every municipality). The election
// opens by itself at its start time once every contest has a candidate, and is
// counted by itself after its end time.

import { $, esc, showMsg, api } from "./api.js";
import { adminCall, loadDistricts, byMirNumber } from "./admin.js";

const form = $("#election-form");
const msg = $(".msg", form);

/** What admins call each contest's list. */
const CONTEST_LIST = {
  MAYOR: "Кандидати за кмет",
  COUNCIL: "Партии и коалиции за общински съвет",
  PARLIAMENT: "Партии и коалиции",
  PRESIDENT: "Кандидатски двойки за президент и вицепрезидент",
  EUROPEAN: "Партии и коалиции",
};

let kinds = [];
let districts = [];
const selected = new Set();          // chosen area ids
const lists = new Map();             // "<contestKind>|<areaId or *>" -> textarea text
const sameEverywhere = new Map();    // contestKind -> boolean

const kind = () => kinds.find((k) => k.id === $("#e-kind").value);
const byName = (a, b) => a.name.localeCompare(b.name, "bg");

// ------------------------------------------------------------------ setup

[kinds, districts] = await Promise.all([adminCall("GET", "/admin/election-kinds"), loadDistricts()]);
$("#e-kind").innerHTML = kinds.map((k) => `<option value="${esc(k.id)}">${esc(k.title)}</option>`).join("");
$("#e-kind").addEventListener("change", () => {
  selected.clear();
  $("#e-name").placeholder = kind().title;
  renderAreas();
});
$("#e-name").placeholder = kind().title;
setDefaultTimes();
renderAreas();

/** Tomorrow 07:00–20:00, the usual Bulgarian polling hours. */
function setDefaultTimes() {
  const d = new Date();
  d.setDate(d.getDate() + 1);
  const day = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
  $("#e-opens").value = day + "T07:00";
  $("#e-closes").value = day + "T20:00";
}

// ------------------------------------------------------------------ areas

function renderAreas() {
  const k = kind();
  const box = $("#e-areas");
  if (k.areaKind === "COUNTRY") {
    box.innerHTML = `<p class="muted" style="margin:0">Тези избори се провеждат в цялата страна.</p>`;
    renderCandidates();
    return;
  }
  const regions = districts.filter((d) => d.kind === "REGION").sort(byMirNumber);
  let rows;
  if (k.areaKind === "REGION") {
    rows = regions.map((r) => item(r.id, r.name, "", "region"));
  } else {
    const munis = districts.filter((d) => d.kind === "MUNICIPALITY");
    rows = [];
    for (const r of regions) {
      const inR = munis.filter((m) => m.parentId === r.id).sort(byName);
      if (!inR.length) continue;
      rows.push(`<label class="grp" data-group="${esc(r.id)}"><input type="checkbox" data-group-box="${esc(r.id)}"> ${esc(r.name)}</label>`);
      rows.push(...inR.map((m) => item(m.id, m.name, r.id, "sub")));
    }
    const loose = munis.filter((m) => !m.parentId).sort(byName);
    if (loose.length) {
      rows.push(`<label class="grp" data-group="none"><input type="checkbox" data-group-box="none"> Без МИР</label>`);
      rows.push(...loose.map((m) => item(m.id, m.name, "none", "sub")));
    }
  }
  box.innerHTML = `<div class="picker">
      <div class="picker-head">
        <input type="search" placeholder="Търсене…" aria-label="Търсене на район">
        <label style="font-weight:400;margin:0"><input type="checkbox" data-all> Всички</label>
        <span class="muted small" data-count></span>
      </div>
      <div class="picker-list">${rows.join("")}</div>
    </div>
    <div class="hint">${k.areaKind === "REGION"
      ? "Изберете многомандатните избирателни райони (МИР)."
      : "Изберете общините. С отметка на МИР се избират всичките му общини."}</div>`;

  const list = $(".picker-list", box);
  list.addEventListener("change", (ev) => {
    const t = ev.target;
    if (t.dataset.groupBox) {
      for (const cb of list.querySelectorAll(`input[data-parent="${CSS.escape(t.dataset.groupBox)}"]`)) {
        if (!cb.closest("label").hidden) toggle(cb, t.checked);
      }
    } else if (t.dataset.id) {
      toggle(t, t.checked);
    }
    syncPicker();
  });
  $("[data-all]", box).addEventListener("change", (ev) => {
    for (const cb of list.querySelectorAll("input[data-id]")) if (!cb.closest("label").hidden) toggle(cb, ev.target.checked);
    syncPicker();
  });
  $("input[type=search]", box).addEventListener("input", (ev) => {
    const q = ev.target.value.trim().toLowerCase();
    for (const cb of list.querySelectorAll("input[data-id]")) {
      cb.closest("label").hidden = q !== "" && !cb.dataset.name.includes(q);
    }
    for (const g of list.querySelectorAll("label.grp")) {
      const kids = list.querySelectorAll(`input[data-parent="${CSS.escape(g.dataset.group)}"]`);
      g.hidden = ![...kids].some((cb) => !cb.closest("label").hidden);
    }
  });
  syncPicker();
}

function item(id, name, parent, cls) {
  return `<label class="${cls}"><input type="checkbox" data-id="${esc(id)}" data-parent="${esc(parent)}"
    data-name="${esc(name.toLowerCase())}"${selected.has(id) ? " checked" : ""}> ${esc(name)}</label>`;
}

function toggle(cb, on) {
  cb.checked = on;
  if (on) selected.add(cb.dataset.id); else selected.delete(cb.dataset.id);
}

/** Group boxes and the counter follow the individual boxes; the candidate lists follow the areas. */
function syncPicker() {
  const box = $("#e-areas");
  for (const g of box.querySelectorAll("[data-group-box]")) {
    const kids = [...box.querySelectorAll(`input[data-parent="${CSS.escape(g.dataset.groupBox)}"]`)];
    const n = kids.filter((cb) => cb.checked).length;
    g.checked = n === kids.length;
    g.indeterminate = n > 0 && n < kids.length;
  }
  const all = [...box.querySelectorAll("input[data-id]")];
  $("[data-all]", box).checked = all.length > 0 && all.every((cb) => cb.checked);
  $("[data-count]", box).textContent = selected.size ? `Избрани: ${selected.size}` : "Няма избрани";
  renderCandidates();
}

// ------------------------------------------------------------------ candidates

/** The areas the contests will be in, in display order. */
function chosenAreas() {
  const k = kind();
  if (k.areaKind === "COUNTRY") return districts.filter((d) => d.kind === "COUNTRY");
  const order = k.areaKind === "REGION" ? byMirNumber : byName;
  return districts.filter((d) => selected.has(d.id)).sort(order);
}

function renderCandidates() {
  const k = kind();
  const areas = chosenAreas();
  const box = $("#e-candidates");
  if (!areas.length) { box.innerHTML = ""; return; }

  box.innerHTML = k.contestKinds.map((ck) => {
    if (!sameEverywhere.has(ck)) sameEverywhere.set(ck, k.areaKind !== "MUNICIPALITY");
    const same = areas.length === 1 || sameEverywhere.get(ck);
    const choice = areas.length > 1 ? `
      <div class="row" style="gap:16px;margin-bottom:8px">
        <label style="font-weight:400;margin:0"><input type="radio" name="same-${ck}" value="1" data-same="${ck}"${same ? " checked" : ""}> Еднакви във всички райони</label>
        <label style="font-weight:400;margin:0"><input type="radio" name="same-${ck}" value="0" data-same="${ck}"${same ? "" : " checked"}> Отделни за всеки район</label>
      </div>` : "";
    const areasHtml = same
      ? textarea(ck, "*", "")
      : `<div class="cand-areas">${areas.map((a) => textarea(ck, a.id, a.name)).join("")}</div>`;
    return `<div class="cand-block"><label>${esc(CONTEST_LIST[ck] || ck)}</label>${choice}${areasHtml}</div>`;
  }).join("") + `<div class="hint" style="margin-bottom:16px">По един на ред. Номерът в бюлетината може да се посочи
    в началото („7. Име“), иначе се номерират поред.</div>`;

  for (const r of box.querySelectorAll("[data-same]")) {
    r.addEventListener("change", () => { sameEverywhere.set(r.dataset.same, r.value === "1"); renderCandidates(); });
  }
  for (const t of box.querySelectorAll("textarea")) {
    t.addEventListener("input", () => lists.set(t.dataset.key, t.value));
  }
}

function textarea(ck, areaId, title) {
  const key = ck + "|" + areaId;
  return `<div>${title ? `<div class="small" style="margin-bottom:4px">${esc(title)}</div>` : ""}
    <textarea data-key="${esc(key)}" spellcheck="false">${esc(lists.get(key) || "")}</textarea></div>`;
}

/** "7. Име" or "Име" per line -> [{code, label}]; throws a Bulgarian message on a problem. */
function parseList(text, where) {
  const out = [];
  const used = new Set();
  let next = 1;
  for (const raw of text.split("\n")) {
    const line = raw.trim();
    if (!line) continue;
    const m = line.match(/^(\d{1,3})\s*[.)\-–]?\s+(.+)$/);
    let code, label;
    if (m) { code = Number(m[1]); label = m[2].trim(); } else { while (used.has(next)) next++; code = next; label = line; }
    if (code < 1) throw new Error(`${where}: номерът трябва да е поне 1.`);
    if (used.has(code)) throw new Error(`${where}: номер ${code} е използван два пъти.`);
    used.add(code);
    next = Math.max(next, code + 1);
    out.push({ code, label });
  }
  if (!out.length) throw new Error(`${where}: въведете поне един кандидат.`);
  return out;
}

// ------------------------------------------------------------------ create

form.addEventListener("submit", async (ev) => {
  ev.preventDefault();
  showMsg(msg, "");
  $("#e-done").innerHTML = "";
  const k = kind();
  const areas = chosenAreas();
  const opens = $("#e-opens").value, closes = $("#e-closes").value;

  // Everything is checked before anything is created.
  let plan;
  try {
    if (!areas.length) throw new Error("Изберете поне един район.");
    if (!opens || !closes) throw new Error("Въведете начало и край.");
    if (new Date(closes) <= new Date(opens)) throw new Error("Краят трябва да е след началото.");
    if (new Date(closes) <= new Date()) throw new Error("Краят трябва да е в бъдещето.");
    plan = new Map();   // "<contestKind>|<areaId>" -> candidates
    for (const ck of k.contestKinds) {
      const same = areas.length === 1 || sameEverywhere.get(ck);
      const shared = same ? parseList(lists.get(ck + "|*") || "", CONTEST_LIST[ck]) : null;
      for (const a of areas) {
        plan.set(ck + "|" + a.id, shared || parseList(lists.get(ck + "|" + a.id) || "", `${CONTEST_LIST[ck]} (${a.name})`));
      }
    }
  } catch (e) {
    showMsg(msg, e.message);
    return msg.scrollIntoView({ block: "center", behavior: "smooth" });
  }

  const button = $("button[type=submit]", form);
  button.disabled = true;
  button.textContent = "Създаване…";
  let electionId = null;
  try {
    const created = await adminCall("POST", "/admin/elections", {
      name: $("#e-name").value.trim() || null,
      kind: k.id,
      districtIds: k.areaKind === "COUNTRY" ? [] : areas.map((a) => a.id),
      opensAt: new Date(opens).toISOString(),
      closesAt: new Date(closes).toISOString(),
    });
    electionId = created.id;
    const detail = await api("GET", "/api/elections/" + electionId);
    for (const c of detail.contests) {
      for (const cand of plan.get(c.kind + "|" + c.districtId) || []) {
        await adminCall("POST", `/admin/contests/${c.id}/candidates`, cand);
      }
    }
    const link = `/admin-election.html?id=${encodeURIComponent(electionId)}`;
    $("#e-done").innerHTML = `<div class="msg ok" style="margin-top:16px">
      Изборите „${esc(created.name)}“ са създадени (${detail.contests.length} ${detail.contests.length === 1 ? "бюлетина" : "бюлетини"}).
      Ще започнат сами в началния час. <a href="${link}">Към изборите</a></div>`;
    lists.clear();
    selected.clear();
    $("#e-name").value = "";
    renderAreas();
    $("#e-done").scrollIntoView({ block: "center", behavior: "smooth" });
  } catch (e) {
    showMsg(msg, electionId
      ? `Изборите са създадени, но не всички кандидати бяха добавени: ${e.message}`
      : e.message);
    if (electionId) {
      $("#e-done").innerHTML = `<p><a href="/admin-election.html?id=${encodeURIComponent(electionId)}">Към изборите</a></p>`;
    }
  } finally {
    button.disabled = false;
    button.textContent = "Създай изборите";
  }
});

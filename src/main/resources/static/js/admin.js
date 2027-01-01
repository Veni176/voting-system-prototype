// Shared by every admin page: checks the admin session, draws the top bar,
// and handles logout.

import { $, api, esc } from "./api.js";

const PAGES = [
  ["admin-elections.html", "Избори"],
  ["admin-register.html", "Добавяне"],
  ["admin-search.html", "Търсене"],
  ["admin-admins.html", "Администратори"],
];

/**
 * Call first on every admin page. `active` is the nav entry to highlight.
 * Returns the logged-in admin ({id, name, expiresAt}); sends anyone else to the admin login.
 */
export async function initAdmin(active) {
  let me;
  try {
    me = await api("GET", "/api/auth/admin/me");
  } catch {
    location.replace("/admin-login.html");
    return new Promise(() => {});   // never resolves: the page is going away
  }
  const header = document.createElement("header");
  header.className = "topbar";
  header.innerHTML = `
    <div class="topbar-inner">
      <a class="brand" href="/admin-elections.html"><span class="flag"></span>Администрация</a>
      <nav class="nav">
        ${PAGES.map(([href, label]) =>
          `<a href="/${href}"${href === active ? ' class="active"' : ""}>${esc(label)}</a>`).join("")}
      </nav>
      <div class="who">
        <span class="muted">${esc(me.name)}</span>
        <button id="admin-logout" class="secondary">Изход</button>
      </div>
    </div>`;
  document.body.prepend(header);
  $("#admin-logout").addEventListener("click", async () => {
    try { await api("POST", "/api/auth/admin/logout"); } catch { /* ends anyway */ }
    location.replace("/admin-login.html");
  });
  return me;
}

/** Wraps an admin action: a 401 means the admin session ran out, so go to the login. */
export async function adminCall(method, url, body) {
  try {
    return await api(method, url, body);
  } catch (e) {
    if (e.status === 401) location.replace("/admin-login.html");
    throw e;
  }
}

/** All areas (municipalities, МИР, the country), sorted by name. */
export function loadDistricts() {
  return adminCall("GET", "/admin/districts");
}

/** МИР in number order (МИР 1, 2 … 31), then any others by name. */
export function byMirNumber(a, b) {
  const n = (d) => Number((d.name.match(/^МИР (\d+)/) || [])[1] || 999);
  return n(a) - n(b) || a.name.localeCompare(b.name, "bg");
}

/**
 * <option>s for an area drop-down, one group per МИР with its municipalities.
 * selectRegions: the МИР itself can be chosen (search); otherwise only municipalities.
 * withCountry: put the whole country first.
 */
export function areaOptions(districts, { selectRegions = false, withCountry = false } = {}) {
  const opt = (d, label = d.name) => `<option value="${esc(d.id)}">${esc(label)}</option>`;
  const byName = (a, b) => a.name.localeCompare(b.name, "bg");
  const municipalities = districts.filter((d) => d.kind === "MUNICIPALITY");
  let html = withCountry ? districts.filter((d) => d.kind === "COUNTRY").map((d) => opt(d)).join("") : "";
  for (const r of districts.filter((d) => d.kind === "REGION").sort(byMirNumber)) {
    const inside = municipalities.filter((m) => m.parentId === r.id).sort(byName);
    if (!inside.length && !selectRegions) continue;
    html += `<optgroup label="${esc(r.name)}">
      ${selectRegions ? opt(r, "Целият " + r.name) : ""}
      ${inside.map((m) => opt(m)).join("")}
    </optgroup>`;
  }
  const loose = municipalities.filter((m) => !m.parentId).sort(byName);
  if (loose.length) html += `<optgroup label="Без МИР">${loose.map((m) => opt(m)).join("")}</optgroup>`;
  return html;
}


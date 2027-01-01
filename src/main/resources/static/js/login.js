// Login with eID and PIN, shared by the voter page (index.html) and the admin
// page (admin-login.html). The page says which with <body data-login="voter|admin">.

import { $, api, esc, showMsg, eidSign, demoPeople, validEgn, CARD_KEY } from "./api.js";

const KIND = document.body.dataset.login;
const CONFIG = {
  voter: { base: "/api/auth", next: "/vote.html" },
  admin: { base: "/api/auth/admin", next: "/admin-elections.html" },
}[KIND];


const form = $("#login-form");
const egnInput = $("#egn");
const pinInput = $("#pin");
const msg = $("#msg");
const button = $("#login-btn");
const buttonText = button.textContent;

form.addEventListener("submit", async (ev) => {
  ev.preventDefault();
  const egn = egnInput.value.trim();
  const pin = pinInput.value.trim();
  if (!validEgn(egn)) return showMsg(msg, "Въведете валидно ЕГН (10 цифри).");
  if (!/^\d{4,8}$/.test(pin)) return showMsg(msg, "ПИН кодът трябва да е от 4 до 8 цифри.");

  showMsg(msg, "");
  button.disabled = true;
  button.textContent = "Вход…";
  try {
    const challenge = await api("POST", CONFIG.base + "/challenge");
    const signed = await eidSign(egn, pin, challenge.payload);
    await api("POST", CONFIG.base + "/login", {
      issuer: "qes",
      nonce: challenge.nonce,
      signature: signed.signature,
      certificateChain: signed.certificateChain,
    });
    if (KIND === "voter") sessionStorage.setItem(CARD_KEY, egn);
    location.href = CONFIG.next;
  } catch (e) {
    showMsg(msg, e.message);
    pinInput.value = "";
    pinInput.focus();
    button.disabled = false;
    button.textContent = buttonText;
  }
});

// Test mode: a list of demo people fills in the ЕГН and PIN.
(async () => {
  const people = await demoPeople();
  const shown = KIND === "admin" ? people.filter((p) => p.admin) : people;
  if (!shown.length) return;
  const box = $("#demo");
  box.classList.remove("hidden");
  $("ul", box).innerHTML = shown.map((p, i) => `
    <li><button type="button" class="secondary" data-i="${i}">
      ${esc(p.name)} <span class="muted">· ${esc(p.districtName || "")}${p.note ? " · " + esc(p.note) : ""}</span>
    </button></li>`).join("");
  box.addEventListener("click", (ev) => {
    const b = ev.target.closest("button[data-i]");
    if (!b) return;
    const p = shown[Number(b.dataset.i)];
    egnInput.value = p.nationalId;
    pinInput.value = p.pin;
    button.focus();
  });
})();

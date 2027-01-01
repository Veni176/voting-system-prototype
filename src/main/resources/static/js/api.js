// Shared helpers for every page: calls to the server, Bulgarian error messages,
// formatting, and the test eID card.

/** Thrown for any answer that isn't 2xx; `message` is already in Bulgarian. */
export class ApiError extends Error {
  constructor(status, serverMessage) {
    super(translate(status, serverMessage));
    this.status = status;
    this.serverMessage = serverMessage;
  }
}

/** JSON request; returns the parsed body (or null for 204). Throws ApiError. */
export async function api(method, url, body) {
  const opts = { method, headers: {}, credentials: "same-origin" };
  if (body !== undefined) {
    opts.headers["Content-Type"] = "application/json";
    opts.body = JSON.stringify(body);
  }
  let res;
  try {
    res = await fetch(url, opts);
  } catch {
    throw new ApiError(0, "network");
  }
  if (res.status === 204) return null;
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { /* not JSON */ }
  if (!res.ok) throw new ApiError(res.status, data && data.error);
  return data;
}

// The server answers in English; the person reading it gets Bulgarian.
const MESSAGES = [
  ["Login failed", "Входът не бе успешен. Проверете ЕГН и ПИН кода."],
  ["Wrong PIN", "Грешен ПИН код."],
  ["Card is locked", "Картата е блокирана след твърде много грешни ПИН кодове."],
  ["No card for this person", "Няма издадена eID карта за това ЕГН."],
  ["PIN must be 4-8 digits", "ПИН кодът трябва да е от 4 до 8 цифри."],
  ["Not eligible to vote: UNDERAGE", "Нямате право на глас: под 18 години."],
  ["Not eligible to vote: NOT_IN_REGISTER", "Не сте вписан(а) в избирателния регистър."],
  ["Not eligible to vote: DISQUALIFIED", "Нямате право на глас."],
  ["Not logged in", "Сесията изтече. Моля, влезте отново."],
  ["Admin authentication required", "Сесията изтече. Моля, влезте отново."],
  ["Your registration changed", "Данните ви в регистъра са променени. Моля, влезте отново."],
  ["You have already voted in this contest", "Вече сте гласували в този избор."],
  ["This contest is not on your ballot", "Този избор не е за вашия район."],
  ["Ballot rejected", "Бюлетината беше отхвърлена. Опитайте отново."],
  ["Not an administrator", "Нямате права на администратор."],
  ["This person is already an administrator", "Този човек вече е администратор."],
  ["You cannot remove yourself", "Не можете да премахнете себе си."],
  ["The last administrator cannot be removed", "Последният администратор не може да бъде премахнат."],
  ["No such administrator", "Няма такъв администратор."],
  ["Invalid national ID", "Невалидно ЕГН."],
  ["Unexpected national ID format", "Невалидно ЕГН."],
  ["National ID check digit is wrong", "Невалидно ЕГН (грешна контролна цифра)."],
  ["Only a municipality belongs to a region", "Само община може да принадлежи към МИР."],
  ["A municipality can only belong to a region", "Общината може да принадлежи само към МИР."],
  ["citizen not found", "Няма човек с това ЕГН в регистъра."],
  ["district not found", "Няма такъв район."],
  ["Choose at least one area", "Изберете поне един район."],
  ["Start and end time are required", "Въведете начало и край."],
  ["closes_at must be after opens_at", "Краят трябва да е след началото."],
  ["The end time must be in the future", "Краят трябва да е в бъдещето."],
  ["Unknown election type", "Непознат вид избори."],
  ["Every ballot needs at least one candidate", "Всяка бюлетина трябва да има поне един кандидат."],
  ["A name is required", "Въведете име."],
  ["This ballot number is already used", "Този номер в бюлетината вече е зает."],
  ["The ballot number must be at least 1", "Номерът в бюлетината трябва да е поне 1."],
  ["Cannot transition election", "Изборът вече е в друго състояние. Презаредете страницата."],
  ["This type of election is not held in this kind of area", "Този вид избори не се провежда в такъв район."],
  ["Name is required", "Въведете име."],
  ["Birth date is required", "Въведете дата на раждане."],
  ["The birth date is in the future", "Датата на раждане е в бъдещето."],
  ["The birth date must be between", "Датата на раждане трябва да е между 1800 и 2099 г."],
  ["Choose a municipality", "Изберете община."],
  ["Invalid ЕГН", "Невалидно ЕГН."],
  ["The ЕГН does not match the birth date", "ЕГН не съответства на датата на раждане."],
  ["No free ЕГН left", "Няма свободно ЕГН за тази дата на раждане."],
  ["No such test citizen", "Няма такъв тестов гражданин."],
];

function translate(status, msg) {
  if (status === 0) return "Няма връзка със сървъра.";
  if (msg) {
    for (const [en, bg] of MESSAGES) if (msg.startsWith(en)) return bg;
    if (msg.includes("setup changes are only allowed in SETUP")) return "Изборът вече е започнал и не може да се променя.";
  }
  if (status === 401) return "Сесията изтече. Моля, влезте отново.";
  if (status === 403) return "Нямате достъп до това действие.";
  if (status === 404) return "Не е намерено.";
  if (status === 409) return "Действието не е възможно в момента.";
  if (status === 429) return "Твърде много опити. Изчакайте минута.";
  return "Възникна грешка. Опитайте отново.";
}

// ------------------------------------------------------------------- DOM

export const $ = (sel, root = document) => root.querySelector(sel);

/** Escapes text for use inside HTML. */
export function esc(s) {
  return String(s ?? "").replace(/[&<>"']/g, (c) =>
    ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);
}

/** Shows a message in a .msg element; an empty text hides it. */
export function showMsg(el, text, kind = "error") {
  el.className = "msg " + kind;
  el.textContent = text || "";
  el.classList.toggle("hidden", !text);
}

const dateTime = new Intl.DateTimeFormat("bg-BG", {
  day: "numeric", month: "long", year: "numeric", hour: "2-digit", minute: "2-digit", timeZone: "Europe/Sofia",
});
const dateOnly = new Intl.DateTimeFormat("bg-BG", { day: "2-digit", month: "2-digit", year: "numeric" });

export const fmtDateTime = (iso) => (iso ? dateTime.format(new Date(iso)) + " ч." : "");
export const fmtDate = (iso) => (iso ? dateOnly.format(new Date(iso)) : "");

export const STATUS = {
  SETUP: ["Подготовка", "setup"],
  OPEN: ["Тече", "open"],
  CLOSED: ["Приключили", ""],
  MIXING: ["Преброяване", ""],
  TALLIED: ["Преброени", ""],
};

export function statusBadge(status) {
  const [label, cls] = STATUS[status] || [status, ""];
  return `<span class="badge ${cls}">${esc(label)}</span>`;
}

export const AREA_KIND = { MUNICIPALITY: "Община", REGION: "МИР", COUNTRY: "Цялата страна" };

// ------------------------------------------------------------- test eID card
//
// The real eID signs on the person's own card reader or phone app. In test
// mode the server's built-in fake eID (/mock-eid) holds the cards: the person
// "inserts" a card by typing its ЕГН, and unlocks it with the PIN.

export async function eidSign(nationalId, pin, payload) {
  return api("POST", "/mock-eid/sign", { nationalId, pin, payload });
}

/** The demo people with test cards, or [] when test mode is off. */
export async function demoPeople() {
  try {
    return await api("GET", "/mock-eid/people");
  } catch {
    return [];
  }
}

/** True if the text is a valid ЕГН (10 digits, correct check digit). */
export function validEgn(egn) {
  if (!/^\d{10}$/.test(egn)) return false;
  const w = [2, 4, 8, 5, 10, 9, 7, 3, 6];
  let sum = 0;
  for (let i = 0; i < 9; i++) sum += Number(egn[i]) * w[i];
  return (sum % 11) % 10 === Number(egn[9]);
}

/** Which card the voter "inserted" at login, so the vote page can ask the same card to sign (test eID only). */
export const CARD_KEY = "vs-card";

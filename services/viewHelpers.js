import hbs from "hbs";

const moneyFormatter = new Intl.NumberFormat("en-PH", {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2
});

export function formatMoney(value) {
  return moneyFormatter.format(Number(value ?? 0));
}

export function formatSignedMoney(value) {
  const n = Number(value ?? 0);
  return n < 0 ? `(${moneyFormatter.format(Math.abs(n))})` : moneyFormatter.format(n);
}

const dateTimeFormatter = new Intl.DateTimeFormat("en-PH", { dateStyle: "medium", timeStyle: "short" });

export function formatDateTime(value) {
  if (!value) return "";
  const d = value instanceof Date ? value : new Date(value);
  return Number.isNaN(d.getTime()) ? "" : dateTimeFormatter.format(d);
}

// Which sidebar section each page opens; a page not listed opens the dashboard section.
const NAV_SECTIONS = {
  accounts: "accounting", journal: "accounting", journalNew: "accounting", fixedAssets: "accounting",
  customers: "sales", invoices: "sales",
  suppliers: "purchases", bills: "purchases", payroll: "purchases", expenseVouchers: "purchases", budget: "reports",
  bankrec: "banking",
  ledger: "reports", trialBalance: "reports", incomeStatement: "reports", balanceSheet: "reports", cashFlow: "reports",
  arAging: "reports", apAging: "reports", vatSummary: "reports", salesBook: "reports", purchaseBook: "reports",
  periodClosing: "admin", auditLog: "admin", recycleBin: "admin", users: "admin", integrations: "admin", setting: "admin",
  backups: "admin", payrollReport: "purchases"
};

export function registerHelpers() {
  hbs.registerHelper("navSection", (activeMenu) => NAV_SECTIONS[activeMenu] ?? "home");
  hbs.registerHelper("formatDateTime", formatDateTime);
  hbs.registerHelper("formatMoney", formatMoney);
  hbs.registerHelper("formatSignedMoney", formatSignedMoney);
  hbs.registerHelper("eq", (a, b) => String(a) === String(b));
  hbs.registerHelper("gt", (a, b) => Number(a) > Number(b));
  hbs.registerHelper("or", (...args) => args.slice(0, -1).some(Boolean));
  hbs.registerHelper("lowercase", (value) => String(value ?? "").toLowerCase());
  // JSON for a data-* attribute; Handlebars escapes the quotes, the browser decodes them.
  hbs.registerHelper("toJson", (value) => JSON.stringify(value ?? null));
  // The last argument Handlebars passes is its options object, so it is dropped.
  hbs.registerHelper("concat", (...args) => args.slice(0, -1).join(""));
  // Embeds data for page scripts; escaping "<" stops a value such as "</script>" from closing the tag.
  hbs.registerHelper(
    "json",
    (value) => new hbs.handlebars.SafeString(JSON.stringify(value ?? null).replace(/</g, "\\u003c"))
  );
}

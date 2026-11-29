// Fills an EMPTY ledger with a small, realistic month of transactions for demos and presentations:
// opening capital, customers and suppliers, sales invoices (paid, partly paid, open), bills and payments.
// Everything goes through the same services as the admin pages, so every entry balances.
//
//   node demo-data.js --yes
//
// It refuses to run when journal entries already exist, so real books are never mixed with demo data.
import { sequelize, Account, AdminUser, Contact, JournalEntry } from "./models/index.js";
import { createContact } from "./services/contactService.js";
import { createDocument, recordPayment } from "./services/invoiceService.js";
import { createJournalEntry } from "./services/journalService.js";
import { addDays, today } from "./services/dateUtils.js";

if (!process.argv.includes("--yes")) {
  console.log("Adds demo transactions to an empty ledger. Run again with --yes to continue.");
  process.exit(0);
}

const day = (offset) => addDays(today(), offset);

try {
  if (await JournalEntry.count()) {
    throw new Error("The ledger already has journal entries; demo data is only added to an empty ledger");
  }
  const admin = await AdminUser.findOne({ where: { role: "admin", status: true }, order: [["admin_user_id", "ASC"]] });
  const by = admin?.admin_user_id ?? null;
  const accounts = new Map((await Account.findAll({ raw: true })).map((a) => [a.code, a.uuid]));
  const acct = (code) => {
    if (!accounts.has(code)) throw new Error(`Account ${code} is missing; run npm run migrate first`);
    return accounts.get(code);
  };

  await createJournalEntry({
    entry_date: day(-30), reference: "OC-001", description: "Owner's opening capital deposited in the bank",
    lines: [{ account: acct("1010"), debit: 250000 }, { account: acct("3000"), credit: 250000 }]
  }, by);
  await createJournalEntry({
    entry_date: day(-30), reference: "PC-001", description: "Petty cash fund",
    lines: [{ account: acct("1000"), debit: 5000 }, { account: acct("1010"), credit: 5000 }]
  }, by);

  const contact = async (type, data) =>
    (await Contact.findOne({ where: { type, name: data.name }, raw: true })) ?? createContact(type, data);
  const abc = await contact("customer", { name: "ABC Trading", email: "orders@abctrading.ph", phone: "0917 123 4567",
    address: "Calapan City, Oriental Mindoro", tin: "123-456-789-000" });
  const mindoro = await contact("customer", { name: "Mindoro Fresh Mart", email: "buyer@mindorofresh.ph",
    phone: "0918 555 0101", address: "Victoria, Oriental Mindoro" });
  const lakeside = await contact("customer", { name: "Lakeside Cafe", phone: "0927 222 3344", address: "Naujan, Oriental Mindoro" });
  const landlord = await contact("supplier", { name: "Sta. Isabel Properties", phone: "043 288 1000",
    address: "Calapan City, Oriental Mindoro", tin: "234-567-890-000" });
  const meralco = await contact("supplier", { name: "ORMECO Electric", phone: "043 288 2000", address: "Calapan City" });
  const supplies = await contact("supplier", { name: "Office Depot PH", email: "sales@officedepot.ph", phone: "0917 800 9000" });

  const invoice = (customer, issued, lines, ref) => createDocument("invoice", {
    contact: customer.uuid, issue_date: day(issued), due_date: day(issued + 30), reference: ref, vat: true,
    lines: lines.map(([description, quantity, price]) => ({ account: acct("4000"), description, quantity, unit_price: price }))
  }, by);
  const bill = (supplier, issued, account, description, amount, ref, vat = false) => createDocument("bill", {
    contact: supplier.uuid, issue_date: day(issued), due_date: day(issued + 15), reference: ref, vat,
    lines: [{ account: acct(account), description, quantity: 1, unit_price: amount }]
  }, by);
  const pay = (doc, offset, amount, ref) => recordPayment(doc.document.uuid, {
    payment_date: day(offset), amount, cash_account: acct("1010"), reference: ref
  }, by);

  const inv1 = await invoice(abc, -25, [["Rice, 50 kg sacks", 40, 2400], ["Cooking oil, 18 L", 10, 1650]], "PO-7781");
  await pay(inv1, -10, inv1.total, "OR-0101");
  const inv2 = await invoice(mindoro, -18, [["Canned goods, assorted cases", 25, 1450]], "PO-2290");
  await pay(inv2, -5, 20000, "OR-0102");
  await invoice(lakeside, -40, [["Coffee beans, 1 kg", 30, 780], ["Sugar, 25 kg", 6, 1900]], "LC-118");
  await invoice(abc, -3, [["Rice, 50 kg sacks", 20, 2400]], "PO-7820");

  const rent = await bill(landlord, -28, "6100", "Store rent for the month", 18000, "SI-INV-550");
  await recordPayment(rent.document.uuid, { payment_date: day(-27), amount: rent.total, cash_account: acct("1010"), reference: "CHK-2001" }, by);
  const power = await bill(meralco, -12, "6200", "Electricity bill", 6350.75, "ORM-88213");
  await recordPayment(power.document.uuid, { payment_date: day(-8), amount: power.total, cash_account: acct("1010"), reference: "PCV-014" }, by);
  await bill(supplies, -6, "6600", "Printer ink, bond paper and receipts", 4280, "ODP-3320", true);

  await createJournalEntry({
    entry_date: day(-2), reference: "PAY-11", description: "Staff salaries for the first half of the month",
    lines: [{ account: acct("6000"), debit: 32000 }, { account: acct("1010"), credit: 32000 }]
  }, by);

  console.log("✅ Demo data added: 3 customers, 3 suppliers, 4 sales invoices, 3 bills, payments and journal entries.");
  console.log("   Open the dashboard, the Trial Balance (debits = credits) and the A/R aging to see it.");
} catch (err) {
  console.error("❌", err.message);
  process.exitCode = 1;
} finally {
  await sequelize.close();
}

# DJ's ERP Accounting: Integration Guide

How to connect your system to the DJ's ERP Accounting module, with ready-to-copy code for
**Node.js (Express)**, **Next.js**, **Nuxt** and **Laravel**.

Prepared by **CJ Mendoza** · DJ's ERP, Accounting module · November 2026

This guide gets you connected. The full reference for every endpoint and field is `docs/ERP-API.md`
in the project repository.

| | |
|---|---|
| Base URL (live) | `https://clean-coral-coyote-24.hostingersite.com/api/v1` |
| Base URL (local) | `http://localhost:3000/api/v1` |
| Auth | `Authorization: Bearer <API key>` |
| Format | JSON in, JSON out. Dates `YYYY-MM-DD`, amounts in pesos (`1500.50`) |

## 1. How it works

```
Your system (POS, HR, Inventory, ...)          DJ's ERP Accounting
  server code  --- HTTPS + API key  ------->   /api/v1  --->  posts to the ledger
               <-- JSON { data } / { error } -               (Audit Log shows "api:<your code>")
```

- Your **server** calls the API. Never call it from browser JavaScript or a mobile app: the key would be visible.
- Every change your system makes follows the accounting rules: entries must balance, closed months
  are locked, inactive accounts cannot be used.
- Send your own id as `external_id` on every create. If the network fails and you retry, the sale is
  **not** booked twice: you get `200` with `meta.duplicate = true`.

## 2. Get an API key

1. Log in to Accounting as an **Administrator**.
2. Open **Administration → ERP Integrations → New integration**.
3. Enter your system's name and a short code (for example `pos`), tick only the permissions you need,
   and save.
4. Copy the key (`xfk_...`). It is shown **once**.

| Permission (scope) | Lets your system |
|---|---|
| `read` (always on) | Read accounts, contacts, journal entries, invoices, bills, reports, change feed |
| `contacts:write` | Create and update customers and suppliers |
| `journal:write` | Post and reverse journal entries |
| `sales:write` | Issue and void sales invoices, record customer payments |
| `purchases:write` | Issue and void supplier bills, record supplier payments |

Put the key and URL in your system's environment file. Every example below reads these two values:

```env
ACCOUNTING_API_URL=https://clean-coral-coyote-24.hostingersite.com/api/v1
ACCOUNTING_API_KEY=xfk_your_key_here
```

## 3. Test the connection first

```bash
# No key needed: is Accounting up?
curl https://clean-coral-coyote-24.hostingersite.com/api/v1/health

# With your key: who am I and what may I do?
curl -H "Authorization: Bearer xfk_your_key_here" \
  https://clean-coral-coyote-24.hostingersite.com/api/v1/
```

The second call returns your system name, your scopes, the company name and the server date.
`401` means the key is wrong or revoked.

## 4. Node.js (Express)

Needs Node 18 or newer (built-in `fetch`).

**`accounting.js`**: one client for the whole app.

```js
const BASE_URL = process.env.ACCOUNTING_API_URL;
const API_KEY = process.env.ACCOUNTING_API_KEY;

export class AccountingError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

export async function accounting(path, { method = "GET", body } = {}) {
  const res = await fetch(`${BASE_URL}${path}`, {
    method,
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      Accept: "application/json",
      ...(body ? { "Content-Type": "application/json" } : {})
    },
    body: body ? JSON.stringify(body) : undefined
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok) throw new AccountingError(res.status, json.error?.message ?? res.statusText);
  return json; // { data, meta? }
}
```

**Use it in a route**: book a POS sale as a paid invoice.

```js
import express from "express";
import { accounting, AccountingError } from "./accounting.js";

const app = express();
app.use(express.json());

// Fail loudly at start-up if the key is wrong.
const { data: me } = await accounting("/");
console.log(`Connected to Accounting as ${me.client.name}`, me.client.scopes);

app.post("/sales/:id/sync", async (req, res) => {
  const sale = req.body; // { customerId, date, items: [{ name, qty, price }], total }
  try {
    const { data: invoice } = await accounting("/invoices", {
      method: "POST",
      body: {
        external_id: `SALE-${req.params.id}`,
        contact: sale.customerId,
        issue_date: sale.date,
        vat: true,
        vat_inclusive: true,
        lines: sale.items.map((i) => ({
          account: "4000", description: i.name, quantity: i.qty, unit_price: i.price
        }))
      }
    });
    await accounting(`/invoices/SALE-${req.params.id}/payments`, {
      method: "POST",
      body: {
        external_id: `PAY-${req.params.id}`, payment_date: sale.date,
        amount: sale.total, cash_account: "1000"
      }
    });
    res.json({ invoice: invoice.number });
  } catch (e) {
    // 400 = an accounting rule (closed month, inactive account): show it, do not retry unchanged.
    if (e instanceof AccountingError) {
      return res.status(e.status === 400 ? 422 : 502).json({ error: e.message });
    }
    throw e;
  }
});

app.listen(4000);
```

## 5. Next.js (App Router)

Keep the key **without** the `NEXT_PUBLIC_` prefix so it never reaches the browser.

**`.env.local`**

```env
ACCOUNTING_API_URL=https://clean-coral-coyote-24.hostingersite.com/api/v1
ACCOUNTING_API_KEY=xfk_your_key_here
```

**`lib/accounting.ts`**

```ts
import "server-only"; // build fails if a client component imports this file

type Options = { method?: string; body?: unknown };

export async function accounting<T = any>(path: string, init: Options = {}) {
  const res = await fetch(`${process.env.ACCOUNTING_API_URL}${path}`, {
    method: init.method ?? "GET",
    headers: {
      Authorization: `Bearer ${process.env.ACCOUNTING_API_KEY}`,
      Accept: "application/json",
      ...(init.body ? { "Content-Type": "application/json" } : {})
    },
    body: init.body ? JSON.stringify(init.body) : undefined,
    cache: "no-store" // accounting data must always be fresh
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(json.error?.message ?? `Accounting API ${res.status}`);
  return json as { data: T; meta?: Record<string, unknown> };
}
```

**Read data in a Server Component**: `app/finance/page.tsx`

```tsx
import { accounting } from "@/lib/accounting";

export default async function FinancePage() {
  const { data: cash } = await accounting("/accounts/1010");
  const { data: income } = await accounting("/reports/income-statement");
  return (
    <main>
      <p>Cash in Bank: ₱{cash.balance}</p>
      <pre>{JSON.stringify(income, null, 2)}</pre>
    </main>
  );
}
```

**Write data from a Route Handler**: `app/api/payroll/route.ts`

```ts
import { accounting } from "@/lib/accounting";

export async function POST(request: Request) {
  const run = await request.json(); // { id, date, gross, tax, contributions, net }
  try {
    const { data, meta } = await accounting("/journal-entries", {
      method: "POST",
      body: {
        external_id: `PAYRUN-${run.id}`,
        entry_date: run.date,
        description: `Payroll ${run.id}`,
        lines: [
          { account: "6000", debit: run.gross },
          { account: "2300", credit: run.tax },
          { account: "2400", credit: run.contributions },
          { account: "1010", credit: run.net }
        ]
      }
    });
    return Response.json({ entry: data.entryNumber, duplicate: Boolean(meta?.duplicate) });
  } catch (e) {
    return Response.json({ error: (e as Error).message }, { status: 422 });
  }
}
```

## 6. Nuxt 3

Private `runtimeConfig` keys exist only on the server, so the API key stays out of the browser.

**`.env`**

```env
NUXT_ACCOUNTING_API_URL=https://clean-coral-coyote-24.hostingersite.com/api/v1
NUXT_ACCOUNTING_API_KEY=xfk_your_key_here
```

**`nuxt.config.ts`**

```ts
export default defineNuxtConfig({
  runtimeConfig: {
    accountingApiUrl: "", // filled from NUXT_ACCOUNTING_API_URL
    accountingApiKey: ""  // filled from NUXT_ACCOUNTING_API_KEY (server only)
  }
});
```

**`server/utils/accounting.ts`**: auto-imported in every server route.

```ts
type Options = { method?: "GET" | "POST" | "PATCH"; body?: any };

export function accounting<T = any>(path: string, opts: Options = {}) {
  const config = useRuntimeConfig();
  return $fetch<{ data: T; meta?: Record<string, unknown> }>(path, {
    baseURL: config.accountingApiUrl,
    method: opts.method ?? "GET",
    headers: { Authorization: `Bearer ${config.accountingApiKey}` },
    body: opts.body
  }).catch((err) => {
    throw createError({
      statusCode: err.statusCode === 400 ? 422 : 502,
      statusMessage: err.data?.error?.message ?? "Accounting API error"
    });
  });
}
```

**Server route**: `server/api/customers.post.ts`

```ts
export default defineEventHandler(async (event) => {
  const body = await readBody(event); // { id, name, email, phone }
  const { data } = await accounting("/contacts", {
    method: "POST",
    body: {
      type: "customer", external_id: `CUST-${body.id}`,
      name: body.name, email: body.email, phone: body.phone
    }
  });
  return { uuid: data.uuid };
});
```

**Page**: `pages/finance.vue`. The page calls your own server route, not Accounting.

```vue
<script setup lang="ts">
const { data } = await useFetch("/api/trial-balance"); // server/api/trial-balance.get.ts
</script>

<template>
  <pre>{{ data }}</pre>
</template>
```

```ts
// server/api/trial-balance.get.ts
export default defineEventHandler(async () => (await accounting("/reports/trial-balance")).data);
```

## 7. Laravel

**`.env`**

```env
ACCOUNTING_API_URL=https://clean-coral-coyote-24.hostingersite.com/api/v1
ACCOUNTING_API_KEY=xfk_your_key_here
```

**`config/services.php`**: add this entry.

```php
'accounting' => [
    'url' => env('ACCOUNTING_API_URL'),
    'key' => env('ACCOUNTING_API_KEY'),
],
```

**`app/Services/AccountingClient.php`**

```php
<?php

namespace App\Services;

use Illuminate\Http\Client\PendingRequest;
use Illuminate\Http\Client\RequestException;
use Illuminate\Support\Facades\Http;
use RuntimeException;

class AccountingClient
{
    private function http(): PendingRequest
    {
        return Http::baseUrl(config('services.accounting.url'))
            ->withToken(config('services.accounting.key'))
            ->acceptJson()
            ->timeout(15)
            // Retry network errors, 409 and 5xx only; a 400 is an accounting rule.
            ->retry(3, 500, fn ($e) => ! $e instanceof RequestException
                || $e->response->status() === 409
                || $e->response->serverError(), throw: false);
    }

    public function get(string $path, array $query = []): array
    {
        return $this->handle($this->http()->get($path, $query));
    }

    public function post(string $path, array $body): array
    {
        return $this->handle($this->http()->post($path, $body));
    }

    private function handle($response): array
    {
        if ($response->failed()) {
            $message = $response->json('error.message') ?? 'Accounting API error';
            throw new RuntimeException($message, $response->status());
        }
        return $response->json(); // ['data' => ..., 'meta' => ...]
    }
}
```

**Controller**: `app/Http/Controllers/PurchaseController.php`, book a supplier bill.

```php
<?php

namespace App\Http\Controllers;

use App\Services\AccountingClient;
use Illuminate\Http\Request;

class PurchaseController extends Controller
{
    public function sync(Request $request, AccountingClient $accounting, int $id)
    {
        try {
            $bill = $accounting->post('/bills', [
                'external_id'   => "PO-{$id}",
                'contact'       => $request->input('supplier_uuid'),
                'issue_date'    => $request->input('date'),
                'vat'           => true,
                'vat_inclusive' => true,
                'lines'         => [[
                    'account'     => '5000',
                    'description' => $request->input('description'),
                    'quantity'    => 1,
                    'unit_price'  => $request->input('amount'),
                ]],
            ]);
            return response()->json(['bill' => $bill['data']['number']]);
        } catch (\RuntimeException $e) {
            $status = $e->getCode() === 400 ? 422 : 502;
            return response()->json(['error' => $e->getMessage()], $status);
        }
    }
}
```

Reading is one line: `app(AccountingClient::class)->get('/reports/balance-sheet')['data']`.

## 8. Most-used endpoints

| Task | Request | Scope |
|---|---|---|
| Check the key | `GET /` | read |
| Chart of accounts | `GET /accounts`, `GET /accounts/1010` | read |
| Customers / suppliers | `GET /contacts?type=customer`, `POST /contacts`, `PATCH /contacts/:id` | contacts:write |
| Journal entry | `POST /journal-entries`, `POST /journal-entries/:id/reverse` | journal:write |
| Sales invoice + payment | `POST /invoices`, `POST /invoices/:id/payments` | sales:write |
| Supplier bill + payment | `POST /bills`, `POST /bills/:id/payments` | purchases:write |
| Reports | `GET /reports/trial-balance`, `/income-statement`, `/balance-sheet`, `/ar-aging`, `/ap-aging` | read |
| What changed in Accounting | `GET /changes?after=<last id>` | read |

Default account codes: `1000` Cash on Hand, `1010` Cash in Bank, `4000` Sales Revenue, `5000` Cost of Goods Sold,
`6000` Salaries and Wages Expense, `2300` Withholding Tax Payable, `2400` SSS, PhilHealth and Pag-IBIG Payable.
Check `GET /accounts` for the real list.

## 9. Errors

Every error looks like `{ "error": { "status": 400, "message": "..." } }`.

| Status | Meaning | What your system should do |
|---|---|---|
| 400 | An accounting rule failed (unbalanced, closed month, inactive account) | Show the message to a person. Do not retry unchanged. |
| 401 | Missing, wrong or revoked key | Check `ACCOUNTING_API_KEY` |
| 403 | The key lacks the scope | Ask the Accounting admin to tick the permission |
| 404 | Record not found | Check the id or `external_id` |
| 409 | Same `external_id` still being processed | Wait a second and retry |
| 5xx / network error | Accounting is down or waking up | Retry later with the same `external_id` |

## 10. Checklist before going live

- [ ] The key is in `.env` on the server, not in code, Git, or browser code.
- [ ] `GET /` returns `200` when your system starts.
- [ ] Every create sends an `external_id`, and `200` with `duplicate: true` counts as success.
- [ ] Your system shows `400` messages to the user instead of retrying.
- [ ] Your entries appear in Accounting under **Audit Log** as `api:<your code>`.

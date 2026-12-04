# BillDesk sync — the cloud half

The app already keeps an outbox (`sync_outbox`) of everything that happened and
sends it when it can. This folder is the receiving end.

**Nothing here has been created in AWS yet.** It is code and a script; the script has
to be run once, by the account owner, in AWS CloudShell.

## What gets created

| Thing | Why | Cost at this scale |
|---|---|---|
| DynamoDB table `skyplus_billdesk` | one item per bill and per khata entry | $0 (on-demand, well inside the free tier) |
| Lambda `skyplus-billdesk-sync` | receives a batch, writes it | $0 (1M requests/month free) |
| IAM role | lets the function write to that one table | $0 |
| HTTP API + API key | the endpoint the till calls | $0 for this volume |

No server, no VPC, nothing to patch. Nothing is billed while the shop is closed.

## Why DynamoDB and not RDS

RDS or Aurora is a database server: roughly $15–45 a month whether or not anyone
uses it, plus VPC and backup work. DynamoDB is on-demand storage with no server.

The trade-off is real and worth stating: DynamoDB has no SQL and no joins, so the
shape of the questions has to be decided up front. For this app that is fine —
reports and analytics are computed **on the phone** from the local Room database.
The cloud copy exists to survive a lost phone and to let two devices agree, not to
run queries. If a reporting dashboard is ever needed, the table can be exported to
S3 and queried there without changing this design.

## The table

One table, two kinds of item, keyed by outlet:

| Key | Value | Example |
|---|---|---|
| `pk` | `OUTLET#<outletId>` | `OUTLET#madurai-main` |
| `sk` | `BILL#<enqueuedAt>#<billId>` | `BILL#1700000000000#7` |
| `sk` | `CREDIT#<enqueuedAt>#<entryId>` | `CREDIT#1700000000100#3` |

Sorting by the time the change was queued means one query returns a day's bills in
the order they were taken.

## Running it

1. Open **AWS CloudShell** in the console (browser terminal, nothing to install).
2. Make sure the region selector says **Asia Pacific (Mumbai) ap-south-1**.
3. From a checkout of this repository:

```bash
bash aws/setup.sh
```

It is safe to run twice — every step checks first. At the end it prints the
endpoint and an API key, and a `curl` line to test it.

## What is not done yet, and is on purpose

- **The API key is not user authentication.** It stops casual abuse of a public URL;
  it does not prove which till is calling. The next step is a Cognito user pool for
  BillDesk, so each device carries its own token and the key disappears.
- **Nothing reads the cloud back yet.** This is upload only. Download and conflict
  handling is the next piece, and `docs/sync-design.md` already describes the policy.
- **The app does not call this endpoint yet.** `RemoteSyncGateway` is the seam; the
  implementation lands once the endpoint exists.

## Tests

The handler's logic is tested without AWS:

```bash
node --test aws/lambda/sync/handler.test.mjs
```

Eight tests cover the key layout, validation, idempotency (the same batch twice
overwrites rather than duplicates), a DynamoDB failure, and unprocessed items being
retried and then reported.

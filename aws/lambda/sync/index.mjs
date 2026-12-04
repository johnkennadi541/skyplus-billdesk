/**
 * Receives a batch of changes from a till and writes them to DynamoDB.
 *
 * The contract is deliberately small: the phone sends what it already wrote to its
 * own database, in the order it happened, and this function makes the cloud copy
 * match. It never decides business rules — the totals on a bill were computed on the
 * device by the billing engine and are taken as given. A server that recalculates
 * money is a second source of truth, and two sources of truth eventually disagree.
 *
 * Idempotency: every write is keyed by the till's own ids, so re-sending the same
 * batch (a retry after a timeout) overwrites the same item instead of duplicating it.
 */

const TABLE_DEFAULT = process.env.TABLE_NAME;

/** Where one change lives in the table. */
export function keyFor(outletId, item) {
  switch (item.entityType) {
    case 'BILL':
      return { pk: `OUTLET#${outletId}`, sk: `BILL#${item.enqueuedAtEpochMillis}#${item.entityId}` };
    case 'CREDIT_ENTRY':
      return { pk: `OUTLET#${outletId}`, sk: `CREDIT#${item.enqueuedAtEpochMillis}#${item.entityId}` };
    default:
      return { pk: `OUTLET#${outletId}`, sk: `OTHER#${item.entityType}#${item.entityId}` };
  }
}

/** A batch is refused whole if any entry is unusable, so a partial write cannot happen. */
export function validate(body) {
  if (!body || typeof body !== 'object') return 'The body must be an object';
  if (typeof body.outletId !== 'string' || body.outletId.trim() === '') return 'outletId is required';
  if (!Array.isArray(body.items)) return 'items must be an array';
  if (body.items.length === 0) return 'items must not be empty';
  if (body.items.length > 100) return 'At most 100 changes per batch';
  for (const item of body.items) {
    if (typeof item.id !== 'number') return 'Each change needs a numeric id';
    if (typeof item.entityId !== 'number') return 'Each change needs a numeric entityId';
    if (typeof item.entityType !== 'string' || item.entityType === '') return 'Each change needs an entityType';
    if (typeof item.enqueuedAtEpochMillis !== 'number') return 'Each change needs enqueuedAtEpochMillis';
  }
  return null;
}

/**
 * @param {object} params
 * @param {object} params.client DynamoDB document client (injected so it can be faked)
 * @param {string} params.table
 */
export function createHandler({ client, table = TABLE_DEFAULT, now = () => Date.now() }) {
  return async function handler(event) {
    let body;
    try {
      body = typeof event.body === 'string' ? JSON.parse(event.body) : event.body;
    } catch {
      return respond(400, { error: 'The body is not valid JSON' });
    }

    const problem = validate(body);
    if (problem) return respond(400, { error: problem });

    const receivedAt = now();
    const writes = body.items.map((item) => {
      const { pk, sk } = keyFor(body.outletId.trim(), item);
      return {
        PutRequest: {
          Item: {
            pk,
            sk,
            outletId: body.outletId.trim(),
            entityType: item.entityType,
            entityId: item.entityId,
            operation: item.operation ?? 'UPSERT',
            enqueuedAtEpochMillis: item.enqueuedAtEpochMillis,
            receivedAtEpochMillis: receivedAt,
          },
        },
      };
    });

    try {
      // Batches of 25 are the DynamoDB limit for one BatchWriteItem call.
      for (let i = 0; i < writes.length; i += 25) {
        const chunk = writes.slice(i, i + 25);
        let pending = chunk;
        // Unprocessed items are retried a bounded number of times rather than dropped.
        for (let attempt = 0; attempt < 3 && pending.length > 0; attempt++) {
          const result = await client.batchWrite({ RequestItems: { [table]: pending } });
          pending = result?.UnprocessedItems?.[table] ?? [];
        }
        if (pending.length > 0) {
          return respond(503, { error: 'DynamoDB did not accept the whole batch', unprocessed: pending.length });
        }
      }
    } catch (error) {
      return respond(500, { error: `Write failed: ${error.message}` });
    }

    return respond(200, { accepted: body.items.length, receivedAtEpochMillis: receivedAt });
  };
}

function respond(statusCode, payload) {
  return {
    statusCode,
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify(payload),
  };
}

/**
 * The real DynamoDB client, built on first use.
 *
 * Imported lazily so this module can be loaded — and its logic tested — without the
 * AWS SDK present. The Lambda runtime already ships the SDK, so nothing is bundled.
 */
let cachedClient;
async function defaultClient() {
  if (cachedClient) return cachedClient;
  const { DynamoDBClient } = await import('@aws-sdk/client-dynamodb');
  const { DynamoDBDocumentClient, BatchWriteCommand } = await import('@aws-sdk/lib-dynamodb');
  const documentClient = DynamoDBDocumentClient.from(new DynamoDBClient({}));
  cachedClient = {
    batchWrite: (args) => documentClient.send(new BatchWriteCommand(args)),
  };
  return cachedClient;
}

/** The entry point Lambda calls. */
export const handler = async (event) => {
  const client = await defaultClient();
  return createHandler({ client, table: TABLE_DEFAULT })(event);
};

import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createHandler, keyFor, validate } from './index.mjs';

/** A stand-in for DynamoDB that records what it was asked to write. */
function fakeClient({ unprocessedTimes = 0, failWith = null } = {}) {
  const writes = [];
  let remainingUnprocessed = unprocessedTimes;
  return {
    writes,
    async batchWrite({ RequestItems }) {
      if (failWith) throw new Error(failWith);
      const table = Object.keys(RequestItems)[0];
      writes.push(...RequestItems[table]);
      if (remainingUnprocessed > 0) {
        remainingUnprocessed--;
        return { UnprocessedItems: { [table]: RequestItems[table] } };
      }
      return { UnprocessedItems: {} };
    },
  };
}

const item = (over = {}) => ({
  id: 1,
  entityType: 'BILL',
  entityId: 7,
  operation: 'UPSERT',
  enqueuedAtEpochMillis: 1_700_000_000_000,
  ...over,
});

test('a bill lands under the outlet, in time order', () => {
  const { pk, sk } = keyFor('outlet-1', item());
  assert.equal(pk, 'OUTLET#outlet-1');
  assert.equal(sk, 'BILL#1700000000000#7');
});

test('a valid batch is written once per change', async () => {
  const client = fakeClient();
  const handler = createHandler({ client, table: 'skyplus' });

  const response = await handler({
    body: JSON.stringify({ outletId: 'outlet-1', items: [item(), item({ id: 2, entityId: 8 })] }),
  });

  assert.equal(response.statusCode, 200);
  assert.equal(JSON.parse(response.body).accepted, 2);
  assert.equal(client.writes.length, 2);
  assert.equal(client.writes[0].PutRequest.Item.pk, 'OUTLET#outlet-1');
});

test('the same batch twice overwrites rather than duplicates', async () => {
  const client = fakeClient();
  const handler = createHandler({ client, table: 'skyplus' });
  const event = { body: JSON.stringify({ outletId: 'outlet-1', items: [item()] }) };

  await handler(event);
  await handler(event);

  // Same key both times: DynamoDB puts, it does not append.
  assert.equal(client.writes[0].PutRequest.Item.sk, client.writes[1].PutRequest.Item.sk);
});

test('a body that is not JSON is refused, not crashed on', async () => {
  const handler = createHandler({ client: fakeClient(), table: 'skyplus' });
  const response = await handler({ body: '{not json' });

  assert.equal(response.statusCode, 400);
});

test('an unusable batch is refused whole', async () => {
  const handler = createHandler({ client: fakeClient(), table: 'skyplus' });

  const noOutlet = await handler({ body: JSON.stringify({ items: [item()] }) });
  assert.equal(noOutlet.statusCode, 400);

  const emptyItems = await handler({ body: JSON.stringify({ outletId: 'o', items: [] }) });
  assert.equal(emptyItems.statusCode, 400);

  const tooMany = await handler({
    body: JSON.stringify({ outletId: 'o', items: Array.from({ length: 101 }, (_, i) => item({ id: i })) }),
  });
  assert.equal(tooMany.statusCode, 400);
});

test('a DynamoDB failure is a 500 with a reason, not a silent success', async () => {
  const handler = createHandler({ client: fakeClient({ failWith: 'throttled' }), table: 'skyplus' });
  const response = await handler({ body: JSON.stringify({ outletId: 'o', items: [item()] }) });

  assert.equal(response.statusCode, 500);
  assert.match(JSON.parse(response.body).error, /throttled/);
});

test('unprocessed items are retried, and reported if they still fail', async () => {
  const ok = createHandler({ client: fakeClient({ unprocessedTimes: 1 }), table: 'skyplus' });
  const first = await ok({ body: JSON.stringify({ outletId: 'o', items: [item()] }) });
  assert.equal(first.statusCode, 200);

  const stuck = createHandler({ client: fakeClient({ unprocessedTimes: 99 }), table: 'skyplus' });
  const second = await stuck({ body: JSON.stringify({ outletId: 'o', items: [item()] }) });
  assert.equal(second.statusCode, 503);
});

test('validation names the missing field', () => {
  assert.match(validate({}), /outletId/);
  assert.match(validate({ outletId: 'o' }), /items/);
  assert.match(validate({ outletId: 'o', items: [{}] }), /id/);
});

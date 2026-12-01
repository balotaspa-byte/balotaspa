import { strict as assert } from 'node:assert';
import { getTicketIdFromQr, resolveScannedTicket } from './scannedTicket';

const origin = 'https://example.test';
assert.equal(getTicketIdFromQr('abc123', origin), 'abc123');
assert.equal(getTicketIdFromQr('https://example.test/ticket/abc123', origin), 'abc123');
assert.equal(getTicketIdFromQr('https://example.test/ticket/a%2Fb', origin), null);
assert.equal(getTicketIdFromQr('..', origin), null);

const entry = { number: '12', type: 'CHANCE', amount: 1, pieces: 1, prize: 60 };
const timestamp = Date.parse('2026-03-05T12:00:00Z');
const ticket = { userId: 'owner', timestamp, total: 1, drawIds: ['draw'], drawNames: ['Sorteo'], entries: [entry] };
const live = { id: 'abc123', data: ticket };
const archived = {
  id: '2026-03-05_abc123',
  data: {
    ticketId: 'abc123', userId: 'owner', businessDate: '2026-03-05', ticketSnapshot: ticket,
    drawEntries: [{ drawId: 'draw', drawName: 'Sorteo', entries: [entry], subtotal: 1 }],
    drawSnapshots: [{ id: 'draw', digitsMode: 2, results: ['12', '34', '56'] }],
  },
};

assert.equal(resolveScannedTicket('abc123', live, [], '2026-03-05').useStoredPrizes, false);
assert.equal(resolveScannedTicket('abc123', live, [], '2026-03-06').useStoredPrizes, true);
const historical = resolveScannedTicket('abc123', null, [archived], '2026-03-06');
assert.equal(historical.useStoredPrizes, true);
assert.equal(historical.ticket.entries[0].prize, 60);
assert.deepEqual(historical.drawSnapshots?.[0].results, ['12', '34', '56']);
assert.throws(() => resolveScannedTicket('abc123', null, [], '2026-03-06'), /No se encontró/);
assert.throws(() => resolveScannedTicket('abc123', live, [archived], '2026-03-06'), /varios tickets/);
assert.throws(() => resolveScannedTicket('abc123', null, [archived, archived], '2026-03-06'), /varios tickets/);
assert.throws(() => resolveScannedTicket('abc123', live, [], '2026-03-04'), /fecha futura/);
assert.throws(() => resolveScannedTicket('abc123', null, [{ ...archived, data: { ...archived.data, drawSnapshots: [] } }], '2026-03-06'), /incompleto/);
assert.throws(() => resolveScannedTicket('abc123', null, [{ ...archived, data: { ...archived.data, userId: 'other' } }], '2026-03-06'), /incompleto/);

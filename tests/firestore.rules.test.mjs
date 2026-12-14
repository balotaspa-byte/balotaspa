import { readFile } from 'node:fs/promises';
import { after, before, beforeEach, test } from 'node:test';
import assert from 'node:assert/strict';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import {
  collection, deleteDoc, deleteField, doc, getDoc, getDocs, increment, orderBy, query,
  runTransaction, setDoc, setLogLevel, updateDoc, where, writeBatch,
} from 'firebase/firestore';

const projectId = process.env.RULES_TEST_PROJECT || 'demo-balotaspa-access';
let env;
let now;
const profile = (id, role = 'VENDEDOR', status = 'active') => ({
  id, name: id, username: id, role, status, commission: 0.25, sellerId: id, pin: '1234',
});
const dbFor = id => env.authenticatedContext(id).firestore();
const ticket = (id, userId = 'seller-a', drawId = 'draw') => {
  const entries = [{ id: 'entry', number: '07', type: 'CHANCE', pieces: 2, amount: 2, status: 'pending' }];
  return {
    id, userId, drawId, drawIds: [drawId], drawNames: ['Sorteo'],
    drawEntries: [{ drawId, drawName: 'Sorteo', entries, subtotal: 2 }], entries,
    entryTypes: ['CHANCE'], total: 2, timestamp: now, commission: 0.5, commissionRateApplied: 0.25,
    sellerId: userId, sellerName: userId, customerName: 'Cliente', sequenceNumber: 1,
    hasResults: false, isWinner: false,
  };
};
const seed = async data => env.withSecurityRulesDisabled(async context => {
  await Promise.all(Object.entries(data).map(([path, value]) => setDoc(doc(context.firestore(), path), value)));
});

before(async () => {
  assert.match(projectId, /^demo-balotaspa-[a-z-]+$/, 'Use an isolated demo project, never production');
  assert.equal(process.env.FIRESTORE_EMULATOR_HOST, '127.0.0.1:8085', 'Run npm run test:rules; never use production');
  setLogLevel('silent');
  env = await initializeTestEnvironment({
    projectId,
    firestore: { host: '127.0.0.1', port: 8085, rules: await readFile(new URL('../firestore.rules', import.meta.url), 'utf8') },
  });
});
beforeEach(async () => {
  now = Date.now();
  await env.clearFirestore();
  await seed({
    'users/admin': profile('admin', 'CEO'),
    'users/seller-a': profile('seller-a'),
    'users/seller-b': profile('seller-b'),
    'users/inactive': profile('inactive', 'VENDEDOR', 'inactive'),
    'users/old-role': profile('old-role', 'USUARIO'),
    'draws/draw': { name: 'Sorteo', isActive: true, drawType: 'normal', closeTimeSort: null },
    'gameSettings/general': { pricePerTime: 1, chancePrices: [], commissionRate: 0.25 },
    'gameSettings/pale': { enabled: false },
    'gameSettings/billete': { enabled: false },
    'gameSettings/private': { private: true },
    'drawAdminSettings/draw': { excessBaseline: { global: { '07': 30 } }, excessThreshold: 50 },
    'tickets/own': ticket('own'),
    'tickets/other': ticket('other', 'seller-b'),
    'archiveRecords/own-old': { ticketId: 'archived', userId: 'seller-a', businessDate: '2026-01-01', timestamp: now - 86400000 },
    'archiveRecords/other-old': { ticketId: 'archived', userId: 'seller-b', businessDate: '2026-01-01', timestamp: now - 86400000 },
    'archivesDaily/own-day': { userId: 'seller-a', businessDate: '2026-01-01' },
    'archivesDaily/other-day': { userId: 'seller-b', businessDate: '2026-01-01' },
    'archivesDaily/own-day/draws/draw': { total: 2 },
    'archivesDaily/other-day/draws/draw': { total: 3 },
  });
});
after(async () => { await env?.cleanup(); });

test('seller can validate their profile but cannot see or administer other users', async () => {
  const db = dbFor('seller-a');
  assert.equal((await assertSucceeds(getDoc(doc(db, 'users/seller-a')))).data().role, 'VENDEDOR');
  await assertFails(getDoc(doc(db, 'users/seller-b')));
  await assertFails(getDocs(collection(db, 'users')));
  await assertSucceeds(updateDoc(doc(db, 'users/seller-a'), { name: 'Nuevo nombre', pin: '123456' }));
  for (const change of [{ role: 'CEO' }, { commission: 1 }, { status: 'active', sellerId: 'seller-b' }, { pin: 'abc' }]) {
    await assertFails(updateDoc(doc(db, 'users/seller-a'), change));
  }
  await assertFails(setDoc(doc(db, 'users/new-user'), profile('new-user')));
  await assertFails(deleteDoc(doc(db, 'users/seller-a')));
});

test('only Admin can set backing, and selling above it still records the full customer ticket', async () => {
  const admin = dbFor('admin');
  const seller = dbFor('seller-a');
  const backing = { baselineDay: 20000, baseline: 1, baselineByDraw: {}, changes: { '20001': 0 } };
  await assertSucceeds(runTransaction(admin, async tx => {
    const refs = ['seller-a', 'seller-b'].map(id => doc(admin, 'users', id));
    for (const ref of refs) await tx.get(ref);
    for (const ref of refs) tx.update(ref, { chanceBackingV1: backing });
  }));
  const own = doc(seller, 'users/seller-a');
  assert.deepEqual((await assertSucceeds(getDoc(own))).get('chanceBackingV1'), backing);
  await assertFails(updateDoc(own, { 'chanceBackingV1.baseline': 10 }));
  await assertFails(getDoc(doc(seller, 'users/seller-b')));
  const sale = ticket('above-backing');
  const ref = doc(seller, 'tickets', sale.id);
  await assertSucceeds(setDoc(ref, sale));
  assert.deepEqual((await assertSucceeds(getDoc(ref))).data(), sale);
});

test('seller can read only the operational draw and price data, never private configuration', async () => {
  const db = dbFor('seller-a');
  await assertSucceeds(getDocs(collection(db, 'draws')));
  for (const id of ['general', 'pale', 'billete']) await assertSucceeds(getDoc(doc(db, 'gameSettings', id)));
  await assertFails(getDoc(doc(db, 'gameSettings/private')));
  await assertFails(getDocs(collection(db, 'gameSettings')));
  await assertFails(getDoc(doc(db, 'drawAdminSettings/draw')));
  await assertFails(updateDoc(doc(db, 'draws/draw'), { results: ['07', '08', '09'] }));
  await assertFails(updateDoc(doc(db, 'gameSettings/general'), { pricePerTime: 0.01 }));
  await assertFails(setDoc(doc(db, 'drawAdminSettings/draw'), { excessThreshold: 0 }));
});

test('password recovery gates sales, archives and settings until a new password session', async () => {
  const cutoff = Math.floor(now / 1000);
  const session = auth_time => env.authenticatedContext('seller-a', { auth_time }).firestore();
  await seed({ 'users/seller-a': { ...profile('seller-a'), passwordChangeRequired: true, passwordValidAfter: cutoff } });
  const temporary = session(cutoff);
  await assertSucceeds(getDoc(doc(temporary, 'users/seller-a')));
  for (const path of ['draws/draw', 'tickets/own', 'archivesDaily/own-day', 'gameSettings/general']) {
    await assertFails(getDoc(doc(temporary, path)));
  }
  await assertFails(setDoc(doc(temporary, 'tickets/new'), ticket('new')));
  await assertFails(updateDoc(doc(temporary, 'users/seller-a'), { name: 'Pendiente', pin: '4321' }));
  await assertFails(updateDoc(doc(temporary, 'users/seller-a'), { passwordChangeRequired: false }));
  await seed({ 'users/seller-a': { ...profile('seller-a'), passwordChangeRequired: false, passwordValidAfter: cutoff + 1 } });
  await assertFails(getDoc(doc(temporary, 'tickets/own')));
  await assertSucceeds(getDoc(doc(session(cutoff + 1), 'tickets/own')));
});

test('even an admin client cannot create, clear or remove a pending password gate', async () => {
  const db = dbFor('admin');
  await seed({ 'users/seller-a': { ...profile('seller-a'), passwordChangeRequired: true, passwordValidAfter: 10, passwordResetLockUntil: 0 } });
  const target = doc(db, 'users/seller-a');
  for (const change of [{ passwordChangeRequired: false }, { passwordValidAfter: 0 }, { passwordResetLockUntil: deleteField() }, { role: 'CEO' }]) {
    await assertFails(updateDoc(target, change));
  }
  await assertFails(setDoc(target, profile('seller-a')));
  await assertFails(deleteDoc(target));
  await assertFails(setDoc(doc(db, 'users/new'), { ...profile('new'), passwordChangeRequired: false }));
  await assertSucceeds(updateDoc(target, { name: 'Nombre corregido' }));
  for (const actor of [db, dbFor('seller-a')]) {
    await assertFails(getDoc(doc(actor, 'privatePasswordRecovery/seller-a')));
    await assertFails(setDoc(doc(actor, 'privatePasswordRecovery/seller-a'), { hash: 'untrusted' }));
  }
});

test('seller ticket listener and QR queries are scoped to their UID, including absent live tickets', async () => {
  const db = dbFor('seller-a');
  const own = query(collection(db, 'tickets'), where('userId', '==', 'seller-a'), where('timestamp', '>=', now - 86400000), orderBy('timestamp', 'desc'));
  assert.deepEqual((await assertSucceeds(getDocs(own))).docs.map(d => d.id), ['own']);
  await assertSucceeds(getDoc(doc(db, 'tickets/own')));
  await assertFails(getDoc(doc(db, 'tickets/other')));
  await assertFails(getDocs(collection(db, 'tickets')));
  await assertFails(getDocs(query(collection(db, 'tickets'), where('userId', '==', 'seller-b'))));
  for (const id of ['own', 'other', 'missing']) {
    const result = await assertSucceeds(getDocs(query(collection(db, 'tickets'), where('userId', '==', 'seller-a'), where('id', '==', id))));
    assert.equal(result.size, id === 'own' ? 1 : 0);
  }
});

test('the migrated report threshold is readable to sellers without exposing cuts or granting edit access', async () => {
  const admin = dbFor('admin');
  const privateRef = doc(admin, 'drawAdminSettings/draw');
  const drawRef = doc(admin, 'draws/draw');
  await assertSucceeds(runTransaction(admin, async tx => {
    const legacy = await tx.get(privateRef);
    await tx.get(drawRef);
    tx.update(drawRef, { reportExcessThreshold: legacy.get('excessThreshold') });
    tx.update(privateRef, { excessThreshold: deleteField() });
  }));
  assert.deepEqual((await getDoc(privateRef)).data(), { excessBaseline: { global: { '07': 30 } } });
  const seller = dbFor('seller-a');
  const draw = doc(seller, 'draws/draw');
  const published = await assertSucceeds(getDoc(draw));
  assert.equal(published.get('reportExcessThreshold'), 50);
  assert.equal(published.get('excessBaseline'), undefined);
  await assertFails(getDoc(doc(seller, 'drawAdminSettings/draw')));
  await assertFails(updateDoc(draw, { reportExcessThreshold: 0 }));
});

test('seller can create, edit and delete own open tickets, not forge ownership or prizes', async () => {
  const db = dbFor('seller-a');
  const ref = doc(db, 'tickets/new');
  await assertSucceeds(setDoc(ref, ticket('new')));
  await assertSucceeds(updateDoc(ref, { customerName: 'Cliente corregido', totalPrize: 0 }));
  for (const change of [
    { userId: 'seller-b' }, { sellerId: 'seller-b' }, { commissionRateApplied: 1 },
    { commission: 2 }, { totalPrize: 600 }, { isPaid: true }, { timestamp: now - 1000 },
    { sequenceNumber: 99 }, { drawIds: ['draw', 'other-draw'] },
  ]) await assertFails(updateDoc(ref, change));
  await assertFails(setDoc(doc(db, 'tickets/forged'), ticket('forged', 'seller-b')));
  await assertFails(updateDoc(doc(db, 'tickets/other'), { customerName: 'Otro' }));
  await assertFails(deleteDoc(doc(db, 'tickets/other')));
  await assertSucceeds(deleteDoc(ref));
});

test('seller cannot modify closed, inactive or historical sales', async () => {
  const db = dbFor('seller-a');
  const minutes = (new Date(now).getUTCHours() * 60 + new Date(now).getUTCMinutes() + 1140) % 1440;
  for (const [id, fields] of Object.entries({
    results: { results: ['07', '08', '09'] },
    inactive: { isActive: false },
    closed: { closeTimeSort: minutes },
  })) {
    await seed({ [`draws/${id}`]: { isActive: true, closeTimeSort: null, ...fields }, [`tickets/${id}`]: ticket(id, 'seller-a', id) });
    await assertFails(setDoc(doc(db, `tickets/new-${id}`), ticket(`new-${id}`, 'seller-a', id)));
    await assertFails(updateDoc(doc(db, `tickets/${id}`), { customerName: 'Cambio' }));
    await assertFails(deleteDoc(doc(db, `tickets/${id}`)));
  }
  await seed({ 'tickets/yesterday': { ...ticket('yesterday'), timestamp: now - 86400000 } });
  await assertSucceeds(getDoc(doc(db, 'tickets/yesterday')));
  await assertFails(updateDoc(doc(db, 'tickets/yesterday'), { customerName: 'Cambio' }));
  await assertFails(deleteDoc(doc(db, 'tickets/yesterday')));
});

test('archives and archived QR results are private to the seller and read-only', async () => {
  const db = dbFor('seller-a');
  const records = query(collection(db, 'archiveRecords'), where('ticketId', '==', 'archived'), where('userId', '==', 'seller-a'));
  assert.deepEqual((await assertSucceeds(getDocs(records))).docs.map(d => d.id), ['own-old']);
  const days = query(collection(db, 'archivesDaily'), where('userId', '==', 'seller-a'), orderBy('businessDate', 'desc'));
  assert.equal((await assertSucceeds(getDocs(days))).size, 1);
  const detail = query(collection(db, 'archiveRecords'), where('businessDate', '==', '2026-01-01'), where('userId', '==', 'seller-a'));
  assert.equal((await assertSucceeds(getDocs(detail))).size, 1);
  for (const path of ['archiveRecords/own-old', 'archivesDaily/own-day', 'archivesDaily/own-day/draws/draw']) {
    await assertSucceeds(getDoc(doc(db, path)));
    await assertFails(updateDoc(doc(db, path), { total: 100 }));
    await assertFails(deleteDoc(doc(db, path)));
  }
  for (const path of ['archiveRecords/other-old', 'archivesDaily/other-day', 'archivesDaily/other-day/draws/draw']) {
    await assertFails(getDoc(doc(db, path)));
  }
  await assertFails(getDocs(collection(db, 'archiveRecords')));
  await assertFails(getDocs(collection(db, 'archivesDaily')));
});

test('scheduled advance sales accumulate across days and only the active occurrence is writable', async () => {
  const dayMs = 86400000;
  const today = Math.floor((now - 18000000) / dayMs);
  const midnight = day => day * dayMs + 18000000;
  const active = today + 2;
  const days = [today - 2, active, active + 5];
  const draw = { isActive: true, scheduleDays: days, scheduleStart: midnight(today - 5), closeTimeSort: 0 };
  await seed({
    'draws/draw': draw,
    'tickets/advance': { ...ticket('advance'), drawDay: active, timestamp: midnight(today - 1) },
    'tickets/archived': { ...ticket('archived'), drawDay: today - 2, timestamp: midnight(today - 3) },
    [`drawPeriods/${today - 2}`]: { drawDay: today - 2, drawId: 'draw' },
  });
  const seller = dbFor('seller-a');
  await assertSucceeds(setDoc(doc(seller, 'tickets/new'), { ...ticket('new'), drawDay: active }));
  await assertFails(setDoc(doc(seller, 'tickets/legacy'), ticket('legacy')));
  await assertFails(setDoc(doc(seller, 'tickets/skip'), { ...ticket('skip'), drawDay: days[2] }));
  await assertSucceeds(updateDoc(doc(seller, 'tickets/advance'), { customerName: 'Corregido' }));
  await assertFails(updateDoc(doc(seller, 'tickets/advance'), { drawDay: days[2] }));
  await assertFails(updateDoc(doc(dbFor('seller-b'), 'tickets/advance'), { customerName: 'Otro' }));
  await assertFails(updateDoc(doc(seller, 'tickets/archived'), { customerName: 'Cambio', drawDay: active }));
  await assertFails(deleteDoc(doc(seller, 'tickets/archived')));
  await assertSucceeds(getDoc(doc(seller, `drawPeriods/${days[0]}`)));
  await assertFails(updateDoc(doc(seller, `drawPeriods/${days[0]}`), { drawDay: active }));
  await assertFails(getDoc(doc(dbFor('inactive'), `drawPeriods/${days[0]}`)));
  await assertSucceeds(deleteDoc(doc(seller, 'tickets/advance')));
});

test('only the Admin can transfer a ticket date inside a marked draw transfer window', async () => {
  const dayMs = 86400000;
  const today = Math.floor((now - 18000000) / dayMs);
  const midnight = day => day * dayMs + 18000000;
  const fromDay = today;
  const toDay = today + 1;
  const startAt = midnight(today - 2);
  const endAt = midnight(today + 1);
  await seed({
    'draws/draw': {
      isActive: true, drawType: 'normal', scheduleDays: [fromDay, toDay],
      scheduleStart: startAt, closeTimeSort: 1439,
      saleTransferFromDay: fromDay, saleTransferToDay: toDay,
      saleTransferStartAt: startAt, saleTransferEndAt: endAt,
    },
    'tickets/transfer': { ...ticket('transfer'), drawDay: fromDay },
    'tickets/seller-transfer': { ...ticket('seller-transfer'), drawDay: fromDay },
    'tickets/outside-window': { ...ticket('outside-window'), timestamp: startAt - 1, drawDay: fromDay },
  });
  const admin = dbFor('admin');
  await assertSucceeds(updateDoc(doc(admin, 'tickets/transfer'), { drawDay: toDay }));
  await assertFails(updateDoc(doc(dbFor('seller-a'), 'tickets/seller-transfer'), { drawDay: toDay }));
  await assertFails(updateDoc(doc(admin, 'tickets/outside-window'), { drawDay: toDay }));
  await assertFails(updateDoc(doc(admin, 'tickets/seller-transfer'), { drawDay: toDay, total: 99 }));
  await assertFails(setDoc(doc(dbFor('seller-a'), 'tickets/new-during-transfer'), {
    ...ticket('new-during-transfer'), drawDay: fromDay,
  }));

  await updateDoc(doc(admin, 'draws/draw'), {
    saleTransferFromDay: deleteField(), saleTransferToDay: deleteField(),
    saleTransferStartAt: deleteField(), saleTransferEndAt: deleteField(),
  });
  await assertFails(updateDoc(doc(admin, 'tickets/seller-transfer'), { drawDay: toDay }));
});

test('on the draw date results or the closing minute freeze sales; an exhausted calendar stays closed', async () => {
  const today = Math.floor((now - 18000000) / 86400000);
  const draw = { isActive: true, scheduleDays: [today], scheduleStart: now - 4 * 86400000 };
  const seller = dbFor('seller-a');
  const advance = { ...ticket('advance'), timestamp: now - 86400000, drawDay: today };
  await seed({ 'draws/draw': { ...draw, closeTimeSort: 1440 }, 'tickets/advance': advance });
  await assertSucceeds(updateDoc(doc(seller, 'tickets/advance'), { customerName: 'Cambio' }));
  await assertSucceeds(setDoc(doc(seller, 'tickets/new'), { ...ticket('new'), drawDay: today }));
  for (const fields of [
    { closeTimeSort: 0 },
    { closeTimeSort: 1440, results: ['12', '34', '56'], resultDay: today },
    { closeTimeSort: 1440, scheduleDays: [today - 1] },
  ]) {
    await seed({ 'draws/draw': { ...draw, ...fields } });
    await assertFails(setDoc(doc(seller, 'tickets/late'), { ...ticket('late'), drawDay: today }));
    await assertFails(updateDoc(doc(seller, 'tickets/advance'), { customerName: 'Otro cambio' }));
    await assertFails(deleteDoc(doc(seller, 'tickets/advance')));
    await assertSucceeds(getDoc(doc(seller, 'tickets/advance')));
  }
});

test('calendar results are saved and removed together with the historical occurrence', async () => {
  const today = Math.floor((now - 18000000) / 86400000);
  const db = dbFor('admin');
  const drawRef = doc(db, 'draws/draw');
  const periodRef = doc(db, `drawPeriods/${today}`);
  const schedule = { scheduleDays: [today, today + 5], scheduleStart: now - 86400000, closeTimeSort: 0 };
  await assertFails(updateDoc(drawRef, { ...schedule, scheduleDays: [today, today] }));
  await assertSucceeds(updateDoc(drawRef, schedule));
  await assertFails(updateDoc(drawRef, { scheduleDays: deleteField() }));
  const results = ['12', '34', '56'];
  const entered = { results, resultDay: today, resultsEnteredAt: now };
  await assertFails(updateDoc(drawRef, entered));
  const save = writeBatch(db);
  save.update(drawRef, entered);
  save.set(periodRef, { drawId: 'draw', drawDay: today, results });
  await assertSucceeds(save.commit());
  const clear = { results: deleteField(), resultDay: deleteField(), resultsEnteredAt: deleteField() };
  await assertFails(updateDoc(drawRef, clear));
  const remove = writeBatch(db);
  remove.update(drawRef, clear);
  remove.update(periodRef, { results: deleteField() });
  await assertSucceeds(remove.commit());
});

test('anonymous, inactive, missing and unsupported profiles cannot access sales', async () => {
  const contexts = [env.unauthenticatedContext().firestore(), dbFor('inactive'), dbFor('missing'), dbFor('old-role')];
  for (const db of contexts) {
    await assertFails(getDocs(collection(db, 'draws')));
    await assertFails(getDoc(doc(db, 'tickets/own')));
    await assertFails(setDoc(doc(db, 'tickets/no-access'), ticket('no-access')));
  }
  await assertSucceeds(getDoc(doc(dbFor('inactive'), 'users/inactive')));
  await assertSucceeds(updateDoc(doc(dbFor('admin'), 'users/seller-a'), { status: 'inactive' }));
  const seller = dbFor('seller-a');
  assert.equal((await assertSucceeds(getDoc(doc(seller, 'users/seller-a')))).data().status, 'inactive');
  await assertFails(getDoc(doc(seller, 'tickets/own')));
});

test('closed draws freeze sales for admin too; admin may only save prizes and commissions', async () => {
  const db = dbFor('admin');
  const minutes = (new Date(now).getUTCHours() * 60 + new Date(now).getUTCMinutes() + 1140) % 1440;
  await assertSucceeds(setDoc(doc(db, 'tickets/admin-open'), ticket('admin-open', 'admin')));
  await assertSucceeds(updateDoc(doc(db, 'tickets/other'), { customerName: 'Corregido' }));
  await assertFails(setDoc(doc(db, 'tickets/for-seller'), ticket('for-seller', 'seller-a')));
  await assertFails(updateDoc(doc(db, 'tickets/other'), { total: 50 }));

  const winner = { id: 'entry', number: '07', type: 'CHANCE', pieces: 2, amount: 2, status: 'winner', prize: 120, winningPosition: 'first' };
  for (const [id, fields] of Object.entries({
    results: { results: ['07', '08', '09'] },
    inactive: { isActive: false },
    closed: { closeTimeSort: minutes },
  })) {
    await seed({
      [`draws/${id}`]: { isActive: true, closeTimeSort: null, ...fields },
      [`tickets/${id}`]: ticket(id, 'seller-a', id),
      [`tickets/admin-${id}`]: ticket(`admin-${id}`, 'admin', id),
    });
    await assertFails(setDoc(doc(db, `tickets/new-${id}`), ticket(`new-${id}`, 'admin', id)));
    await assertFails(setDoc(doc(db, `tickets/${id}`), { ...ticket(id, 'seller-a', id), customerName: 'Cambio' }));
    for (const change of [
      { customerName: 'Cambio' }, { total: 50 }, { drawIds: ['draw'], drawId: 'draw' }, { timestamp: now - 1000 },
      { userId: 'admin' }, { sellerId: 'admin' }, { sellerName: 'Otro' }, { sequenceNumber: 99 }, { isPaid: true },
      { entries: [winner, { ...winner, id: 'extra', number: '08' }] },
      { drawEntries: [{ drawId: id, drawName: 'Sorteo', entries: [winner], subtotal: 50 }] },
      { commission: 5, commissionRateApplied: 0.5 },
    ]) await assertFails(updateDoc(doc(db, `tickets/${id}`), change));
    await assertFails(deleteDoc(doc(db, `tickets/${id}`)));
    await assertFails(updateDoc(doc(db, `tickets/admin-${id}`), { customerName: 'Cambio' }));
    await assertFails(deleteDoc(doc(db, `tickets/admin-${id}`)));

    await assertSucceeds(updateDoc(doc(db, `tickets/${id}`), {
      ...ticket(id, 'seller-a', id),
      entries: [winner], drawEntries: [{ drawId: id, drawName: 'Sorteo', entries: [winner], subtotal: 2 }],
      totalPrize: 120, hasResults: true, isWinner: true,
    }));
    await assertSucceeds(updateDoc(doc(db, `tickets/${id}`), { commission: 1, commissionRateApplied: 0.5 }));
  }
  await assertFails(updateDoc(doc(dbFor('seller-a'), 'tickets/results'), { totalPrize: 0, hasResults: false, isWinner: false }));
});

test('admin can administer both roles, results and all records without leaking private draw fields', async () => {
  const db = dbFor('admin');
  await assertSucceeds(getDocs(collection(db, 'users')));
  await assertSucceeds(getDocs(collection(db, 'tickets')));
  await assertSucceeds(getDocs(collection(db, 'archiveRecords')));
  await assertSucceeds(setDoc(doc(db, 'users/new-seller'), profile('new-seller')));
  await assertSucceeds(setDoc(doc(db, 'users/new-admin'), profile('new-admin', 'CEO')));
  await assertFails(setDoc(doc(db, 'users/new-leader'), profile('new-leader', 'USUARIO')));
  await assertSucceeds(updateDoc(doc(db, 'draws/draw'), { results: ['07', '08', '09'] }));
  await assertSucceeds(updateDoc(doc(db, 'tickets/other'), { totalPrize: 120, hasResults: true, isWinner: true }));
  await assertSucceeds(updateDoc(doc(db, 'drawAdminSettings/draw'), { excessThreshold: 75 }));
  await assertSucceeds(updateDoc(doc(db, 'gameSettings/general'), { pricePerTime: 2 }));
  await assertFails(updateDoc(doc(db, 'draws/draw'), { excessBaseline: { global: { '07': 30 } } }));
  await assertSucceeds(deleteDoc(doc(db, 'users/new-seller')));
});

test('sale limits: counters are shared by active users, only admin configures limits or deletes counters', async () => {
  const counter = (drawId = 'draw', businessDate = '2026-01-01', numbers = { '07': 2 }) => ({ drawId, businessDate, numbers });
  const seller = dbFor('seller-a');
  const sale = writeBatch(seller);
  sale.set(doc(seller, 'tickets/limited'), ticket('limited'));
  sale.set(doc(seller, 'saleCounters/draw_2026-01-01'), { drawId: 'draw', businessDate: '2026-01-01', numbers: { '07': increment(2) } }, { merge: true });
  await assertSucceeds(sale.commit());
  assert.equal((await assertSucceeds(getDoc(doc(dbFor('seller-b'), 'saleCounters/draw_2026-01-01')))).data().numbers['07'], 2);

  for (const [id, data] of [
    ['draw_2026-01-02', counter()],
    ['other_2026-01-01', counter()],
    ['draw_2026-1-1', counter('draw', '2026-1-1')],
    ['draw_2026-01-01', { ...counter(), userId: 'seller-a' }],
    ['draw_2026-01-01', { ...counter(), numbers: 5 }],
  ]) await assertFails(setDoc(doc(seller, 'saleCounters', id), data));
  await assertFails(deleteDoc(doc(seller, 'saleCounters/draw_2026-01-01')));
  for (const db of [env.unauthenticatedContext().firestore(), dbFor('inactive')]) {
    await assertFails(getDoc(doc(db, 'saleCounters/draw_2026-01-01')));
    await assertFails(setDoc(doc(db, 'saleCounters/draw_2026-01-02'), counter('draw', '2026-01-02')));
  }

  await assertFails(updateDoc(doc(seller, 'users/seller-a'), { saleLimits: { perNumber: 0, total: 0 } }));
  await assertFails(updateDoc(doc(seller, 'gameSettings/general'), { saleLimits: { perSeller: {}, shared: {} } }));
  const admin = dbFor('admin');
  await assertSucceeds(updateDoc(doc(admin, 'users/seller-a'), { saleLimits: { perNumber: 10, total: 100 } }));
  await assertSucceeds(updateDoc(doc(admin, 'users/seller-a'), { saleLimits: deleteField() }));
  await assertSucceeds(setDoc(doc(admin, 'gameSettings/general'), { saleLimits: { perSeller: { perNumber: 5 }, shared: { total: 500 } } }, { merge: true }));
  await assertSucceeds(setDoc(doc(admin, 'saleCounters/draw_2026-01-01'), counter('draw', '2026-01-01', { '07': 4 })));
  await assertSucceeds(deleteDoc(doc(admin, 'saleCounters/draw_2026-01-01')));
});

test('results from a previous business day no longer close the draw; today\'s and undated results still do', async () => {
  const results = ['07', '08', '09'];
  await seed({
    'draws/yesterday': { isActive: true, closeTimeSort: null, results, resultsEnteredAt: now - 2 * 86400000 },
    'draws/today': { isActive: true, closeTimeSort: null, results, resultsEnteredAt: now },
    'draws/undated': { isActive: true, closeTimeSort: null, results },
  });
  for (const user of ['seller-a', 'admin']) {
    const db = dbFor(user);
    await assertSucceeds(setDoc(doc(db, `tickets/${user}-yesterday`), ticket(`${user}-yesterday`, user, 'yesterday')));
    await assertFails(setDoc(doc(db, `tickets/${user}-today`), ticket(`${user}-today`, user, 'today')));
    await assertFails(setDoc(doc(db, `tickets/${user}-undated`), ticket(`${user}-undated`, user, 'undated')));
  }
});

test('admin archives the results of a previous day and clears them from the draw; sellers cannot touch the archive', async () => {
  await seed({ 'draws/old': { isActive: true, closeTimeSort: null, results: ['07', '08', '09'], resultsEnteredAt: now - 2 * 86400000 } });
  const archive = {
    businessDate: '2026-01-01', drawId: 'old', drawName: 'Sorteo', drawTime: '21:30', drawTimeSort: 1290,
    results: ['07', '08', '09'], enteredAt: now - 2 * 86400000, archivedAt: now,
  };
  const admin = dbFor('admin');
  const archiving = writeBatch(admin);
  archiving.set(doc(admin, 'archives/2026-01-01_old'), archive);
  archiving.update(doc(admin, 'draws/old'), { results: deleteField(), resultsEnteredAt: deleteField() });
  await assertSucceeds(archiving.commit());
  const cleared = (await assertSucceeds(getDoc(doc(admin, 'draws/old')))).data();
  assert.equal(cleared.results, undefined);
  assert.equal(cleared.resultsEnteredAt, undefined);
  const byDate = query(collection(admin, 'archives'), where('businessDate', '==', '2026-01-01'));
  assert.deepEqual((await assertSucceeds(getDocs(byDate))).docs.map(d => d.id), ['2026-01-01_old']);

  const seller = dbFor('seller-a');
  await assertFails(getDoc(doc(seller, 'archives/2026-01-01_old')));
  await assertFails(getDocs(collection(seller, 'archives')));
  await assertFails(setDoc(doc(seller, 'archives/forged'), archive));
  await assertFails(updateDoc(doc(seller, 'draws/old'), { results: deleteField() }));
});

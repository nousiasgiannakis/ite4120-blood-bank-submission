import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import { bloodTypeLabel, operationUnitSlots, showOperationAllocation } from './bloodbank-presentation.mjs';

test('the simulated date footer is fixed at the bottom left', async () => {
  const source = await readFile(new URL('./BloodBankApp.tsx', import.meta.url), 'utf8');
  const footer = source.match(/<footer\s+aria-label="Current simulated date"[\s\S]*?<\/footer>/)?.[0];
  assert.ok(footer, 'date footer exists');
  assert.match(footer, /position:\s*'fixed'/);
  assert.match(footer, /left:\s*16/);
  assert.match(footer, /bottom:\s*8/);
  assert.doesNotMatch(footer, /right:/);
});

test('planned operations keep unit boxes before, on and after their scheduled day', () => {
  for (const daysFromToday of [5, 0, -5]) {
    assert.equal(showOperationAllocation({
      status: 'PLANNED',
      daysFromToday,
      scheduleAssessment: daysFromToday < 0 ? 'DELAYED' : 'UPCOMING',
    }), true);
  }
  assert.equal(showOperationAllocation({ status: 'COMPLETED', daysFromToday: -5 }), false);
  assert.equal(showOperationAllocation({ status: 'CANCELLED', daysFromToday: -5 }), false);
});

test('operation units render one box per need and fill reserved boxes only', () => {
  assert.deepEqual(operationUnitSlots(3, 2), [true, true, false]);
  assert.deepEqual(operationUnitSlots(2, 0), [false, false]);
  assert.deepEqual(operationUnitSlots(1, 5), [true]);
});

test('assignment options contain only available compatible units', async () => {
  const { compatibleAvailableUnits } = await import('./bloodbank-presentation.mjs');
  const units = [
    { id: 1, status: 'AVAILABLE', bloodTypeCode: 'O_NEG' },
    { id: 2, status: 'AVAILABLE', bloodTypeCode: 'A_POS' },
    { id: 3, status: 'AVAILABLE', bloodTypeCode: 'B_POS' },
    { id: 4, status: 'QUARANTINED', bloodTypeCode: 'O_NEG' },
  ];
  assert.deepEqual(compatibleAvailableUnits(units, 'A_POS').map((u) => u.id), [1, 2]);
  assert.deepEqual(compatibleAvailableUnits(units, 'O_NEG').map((u) => u.id), [1]);
});

test('canonical blood-type codes map to familiar labels', () => {
  assert.deepEqual(
    ['O_POS', 'O_NEG', 'AB_POS', 'AB_NEG', 'A_POS', 'A_NEG', 'B_POS', 'B_NEG'].map(bloodTypeLabel),
    ['O+', 'O-', 'AB+', 'AB-', 'A+', 'A-', 'B+', 'B-'],
  );
  assert.equal(bloodTypeLabel('UNKNOWN'), 'UNKNOWN');
});

test('expiry bands distribute shelf life from red and handle expired and beyond shelf life', async () => {
  const { expiryBand } = await import('./bloodbank-presentation.mjs');
  for (const [days, band] of [[-1, 'expired'], [0, 'expired'], [1, 'red'], [11, 'red'], [12, 'orange'], [22, 'orange'], [23, 'yellow'], [32, 'yellow'], [33, 'green'], [42, 'green'], [43, 'green']]) {
    assert.equal(expiryBand(days, 42), band, `${days} days`);
  }
  assert.deepEqual([1, 2, 3, 4].map((days) => expiryBand(days, 3)), ['red', 'orange', 'yellow', 'green']);
  assert.deepEqual([1, 2].map((days) => expiryBand(days, 1)), ['red', 'green']);
});

test('remaining days use calendar dates including leap day and scheduled dates', async () => {
  const { remainingDays, expiryBand } = await import('./bloodbank-presentation.mjs');
  assert.equal(remainingDays('2028-03-01', '2028-02-28'), 2);
  assert.equal(remainingDays('2026-12-01', '2026-11-30T23:30:00'), 1);
  assert.equal(expiryBand(remainingDays('2026-12-23', '2026-11-22'), 42), 'yellow');
  assert.equal(expiryBand(remainingDays('2026-12-23', '2026-12-22T12:00:00'), 42), 'red');
});

test('replacement eligibility requires availability compatibility and expiry strictly after both dates', async () => {
  const { eligibleUnit, affectedReservations } = await import('./bloodbank-presentation.mjs');
  const operation = { requestedBloodTypeCode: 'A_POS', scheduledAt: '2026-12-01T10:00:00' };
  const unit = { id: 1, bloodTypeCode: 'O_NEG', status: 'AVAILABLE', expiresOn: '2026-12-02' };
  assert.equal(eligibleUnit(unit, operation, '2026-11-22'), true);
  assert.equal(eligibleUnit({ ...unit, expiresOn: '2026-12-01' }, operation, '2026-11-22'), false);
  assert.equal(eligibleUnit(unit, operation, '2026-12-02'), false);
  assert.equal(eligibleUnit({ ...unit, bloodTypeCode: 'B_POS' }, operation, '2026-11-22'), false);
  assert.equal(eligibleUnit({ ...unit, status: 'QUARANTINED' }, operation, '2026-11-22'), false);
  assert.deepEqual(affectedReservations([unit, { ...unit, id: 2, expiresOn: '2026-12-01' }], operation.scheduledAt).map((u) => u.id), [2]);
});

test('short shelf lives and remainder distributions preserve ordered bands', async () => {
  const { expiryBand } = await import('./bloodbank-presentation.mjs');
  assert.deepEqual([1, 2, 3].map((n) => expiryBand(n, 2)), ['red', 'orange', 'green']);
  assert.deepEqual([1, 2, 3, 4, 5, 6].map((n) => expiryBand(n, 5)), ['red', 'red', 'orange', 'yellow', 'green', 'green']);
});

test('operation-day boundary rejects equal expiry and accepts the following day', async () => {
  const { eligibleUnit, affectedReservations } = await import('./bloodbank-presentation.mjs');
  const operation = { requestedBloodTypeCode: 'O_POS', scheduledAt: '2026-11-24T00:00:00Z' };
  const equal = { bloodTypeCode: 'O_NEG', status: 'AVAILABLE', expiresOn: '2026-11-24' };
  const after = { ...equal, expiresOn: '2026-11-25' };
  assert.equal(eligibleUnit(equal, operation, '2026-11-22'), false);
  assert.equal(eligibleUnit(after, operation, '2026-11-22'), true);
  assert.deepEqual(affectedReservations([equal, after], operation.scheduledAt), [equal]);
});

test('operation picker values retain their calendar day and time at the UTC API boundary', async () => {
  const dayjs = (await import('dayjs')).default;
  const { serializeOperationTime, operationTimeForPicker, operationDate } = await import('./bloodbank-presentation.mjs');
  const previous = process.env.TZ;
  try {
    for (const zone of ['Europe/Tallinn', 'America/Los_Angeles']) {
      process.env.TZ = zone;
      for (const selected of ['2026-11-24T00:30:00', '2026-11-24T23:30:00']) {
        const api = serializeOperationTime(dayjs(selected));
        assert.equal(api, `${selected}Z`, `${zone} ${selected}`);
        assert.equal(operationDate(api), '2026-11-24');
        assert.equal(operationTimeForPicker(api).format('YYYY-MM-DDTHH:mm:ss'), selected);
      }
    }
  } finally { process.env.TZ = previous; }
});

test('stored operation instants and expiry decisions use the canonical UTC calendar date', async () => {
  const { operationDate, operationTimeForPicker, affectedReservations, eligibleUnit } = await import('./bloodbank-presentation.mjs');
  const scheduledAt = '2026-11-24T00:30:00+02:00';
  assert.equal(operationDate(scheduledAt), '2026-11-23');
  assert.equal(operationTimeForPicker(scheduledAt).format('YYYY-MM-DD HH:mm'), '2026-11-23 22:30');
  const unit = { status: 'AVAILABLE', bloodTypeCode: 'O_NEG', expiresOn: '2026-11-24' };
  assert.deepEqual(affectedReservations([unit], scheduledAt), []);
  assert.equal(eligibleUnit(unit, { requestedBloodTypeCode: 'O_NEG', scheduledAt }, '2026-11-22'), true);
  assert.deepEqual(affectedReservations([unit], '2026-11-24T00:30:00Z'), [unit]);
});

test('editing a UTC time in a local daylight-saving gap preserves the stored wall clock', async () => {
  const { operationTimeForPicker, serializeOperationTime } = await import('./bloodbank-presentation.mjs');
  const previous = process.env.TZ;
  try {
    process.env.TZ = 'Europe/Tallinn';
    const saved = '2026-03-29T03:30:00Z';
    assert.equal(operationTimeForPicker(saved).format('YYYY-MM-DD HH:mm'), '2026-03-29 03:30');
    assert.equal(serializeOperationTime(operationTimeForPicker(saved)), saved);
  } finally { process.env.TZ = previous; }
});

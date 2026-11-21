import assert from 'node:assert/strict';
import test from 'node:test';
import { bloodTypeLabel, operationUnitSlots, showOperationAllocation } from './bloodbank-presentation.mjs';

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

test('canonical blood-type codes map to familiar labels', () => {
  assert.deepEqual(
    ['O_POS', 'O_NEG', 'AB_POS', 'AB_NEG', 'A_POS', 'A_NEG', 'B_POS', 'B_NEG'].map(bloodTypeLabel),
    ['O+', 'O-', 'AB+', 'AB-', 'A+', 'A-', 'B+', 'B-'],
  );
  assert.equal(bloodTypeLabel('UNKNOWN'), 'UNKNOWN');
});

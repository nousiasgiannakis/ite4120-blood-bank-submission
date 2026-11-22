import dayjs from 'dayjs';
import utc from 'dayjs/plugin/utc.js';

dayjs.extend(utc);

const bloodTypeLabels = {
  O_POS: 'O+',
  O_NEG: 'O-',
  AB_POS: 'AB+',
  AB_NEG: 'AB-',
  A_POS: 'A+',
  A_NEG: 'A-',
  B_POS: 'B+',
  B_NEG: 'B-',
};

export function bloodTypeLabel(code) {
  return bloodTypeLabels[code] ?? code;
}

export function operationUnitSlots(requiredUnits, allocatedUnits) {
  const required = Math.max(0, Math.floor(requiredUnits ?? 0));
  const allocated = Math.min(required, Math.max(0, Math.floor(allocatedUnits ?? 0)));
  return Array.from({ length: required }, (_, index) => index < allocated);
}

export function showOperationAllocation(operation) {
  return operation?.status === 'PLANNED';
}

export function serializeOperationTime(value) {
  return value.format('YYYY-MM-DDTHH:mm:ss[Z]');
}

export function operationDate(value) {
  return dayjs.utc(value).format('YYYY-MM-DD');
}

export function operationTimeForPicker(value) {
  return dayjs.utc(value);
}

export function remainingDays(expiresOn, referenceDate) {
  const utcDay = (value) => {
    const [year, month, day] = value.slice(0, 10).split('-').map(Number);
    return Date.UTC(year, month - 1, day);
  };
  return Math.round((utcDay(expiresOn) - utcDay(referenceDate)) / 86400000);
}

export function expiryBand(days, shelfLife) {
  if (days <= 0) return 'expired';
  const base = Math.floor(shelfLife / 4);
  const remainder = shelfLife % 4;
  let end = 0;
  for (const [index, color] of ['red', 'orange', 'yellow', 'green'].entries()) {
    end += base + (index < remainder ? 1 : 0);
    if (days <= end) return color;
  }
  return 'green';
}

export function compatible(recipient, unit) {
  const table = {
    O_NEG: ['O_NEG'], O_POS: ['O_NEG', 'O_POS'], A_NEG: ['O_NEG', 'A_NEG'],
    A_POS: ['O_NEG', 'O_POS', 'A_NEG', 'A_POS'], B_NEG: ['O_NEG', 'B_NEG'],
    B_POS: ['O_NEG', 'O_POS', 'B_NEG', 'B_POS'], AB_NEG: ['O_NEG', 'A_NEG', 'B_NEG', 'AB_NEG'],
    AB_POS: ['O_NEG', 'O_POS', 'A_NEG', 'A_POS', 'B_NEG', 'B_POS', 'AB_NEG', 'AB_POS'],
  };
  return table[recipient]?.includes(unit) ?? false;
}

export function compatibleAvailableUnits(units, recipient) {
  return units.filter((unit) => unit.status === 'AVAILABLE' && compatible(recipient, unit.bloodTypeCode));
}

export function eligibleUnit(unit, operation, simulatedDate) {
  return unit.status === 'AVAILABLE' && compatible(operation.requestedBloodTypeCode, unit.bloodTypeCode)
    && remainingDays(unit.expiresOn, simulatedDate) > 0 && remainingDays(unit.expiresOn, operationDate(operation.scheduledAt)) > 0;
}

export function affectedReservations(units, scheduledAt) {
  return units.filter((unit) => remainingDays(unit.expiresOn, operationDate(scheduledAt)) <= 0);
}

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

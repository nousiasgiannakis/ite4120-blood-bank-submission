export function bloodTypeLabel(code: string): string;
export function operationUnitSlots(requiredUnits: number, allocatedUnits?: number): boolean[];
export function showOperationAllocation(operation: { status: string; daysFromToday?: number; scheduleAssessment?: string }): boolean;
export function remainingDays(expiresOn: string, referenceDate: string): number;
export function expiryBand(days: number, shelfLife: number): 'expired' | 'red' | 'orange' | 'yellow' | 'green';
export function compatible(recipient: string, unit: string): boolean;
export function compatibleAvailableUnits<T extends { status: string; bloodTypeCode: string }>(units: T[], recipient: string): T[];
export function eligibleUnit(unit: {status: string; bloodTypeCode: string; expiresOn: string}, operation: {requestedBloodTypeCode: string; scheduledAt: string}, simulatedDate: string): boolean;
export function affectedReservations<T extends {expiresOn: string}>(units: T[], scheduledAt: string): T[];

export function serializeOperationTime(value: import('dayjs').Dayjs): string;
export function operationTimeForPicker(value: string): import('dayjs').Dayjs;
export function operationDate(value: string): string;

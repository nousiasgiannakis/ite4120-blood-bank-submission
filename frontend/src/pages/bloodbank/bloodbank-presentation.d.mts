export function bloodTypeLabel(code: string): string;
export function operationUnitSlots(requiredUnits: number, allocatedUnits?: number): boolean[];
export function showOperationAllocation(operation: { status: string; daysFromToday?: number; scheduleAssessment?: string }): boolean;

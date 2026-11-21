const authHeaders = (): Record<string, string> => ({ Authorization: 'Bearer blood-bank-demo' });

async function handle<T>(response: Response): Promise<T> {
  if (!response.ok) {
    const problem = await response.json().catch(() => null);
    throw new Error(problem?.detail || `HTTP ${response.status}`);
  }
  if (response.status === 204) return undefined as T;
  return response.json();
}

async function get<T>(path: string): Promise<T> {
  return fetch(path, { headers: authHeaders() }).then((response) => handle<T>(response));
}

async function post<T>(path: string, body: unknown): Promise<T> {
  return fetch(path, {
    method: 'POST',
    headers: { ...authHeaders(), 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  }).then((response) => handle<T>(response));
}

async function put<T>(path: string, body: unknown): Promise<T> {
  return fetch(path, {
    method: 'PUT',
    headers: { ...authHeaders(), 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  }).then((response) => handle<T>(response));
}

export interface Donor {
  id: number;
  donorCode: string;
  displayName: string;
  bloodTypeCode: string;
  lastDonationDate: string | null;
  cooldownDaysRemaining: number;
}

export interface Donation {
  id: number;
  donorId: number;
  donatedOn: string;
  volumeMl: number;
  result: 'ACCEPTED' | 'REJECTED' | 'LOW_VOLUME';
}

export interface BloodBankConfig {
  shelfLifeDays: number;
  minimumDonationMl: number;
  maximumDonationMl: number;
  cooldownDays: number;
  recentDonationWarningDays: number;
  simulatedDate: string;
}

export interface BloodUnit {
  id: number;
  unitCode: string;
  donationId: number;
  bloodTypeCode: string;
  status: string;
  expiresOn: string;
}

export interface SurgeryRoom {
  code: string;
  name: string;
}

export interface Operation {
  id: number;
  operationCode: string;
  surgeryRoomCode: string;
  scheduledAt: string;
  originalScheduledAt: string;
  completedAt?: string;
  requestedBloodTypeCode: string;
  requiredUnits: number;
  allocatedUnits?: number;
  status: string;
  daysFromToday: number;
  scheduleAssessment: string;
}

export interface UnitEvent {
  id: number;
  eventType: string;
  occurredAt: string;
  operationId?: number;
  note?: string;
}

export const bloodBankApi = {
  donors: () => get<Donor[]>('/api/bloodbank/donors'),
  createDonor: (body: Omit<Donor, 'id'>) => post<Donor>('/api/bloodbank/donors', body),
  donations: () => get<Donation[]>('/api/bloodbank/donations'),
  recentDonations: (donorId: number) => get<Donation[]>(`/api/bloodbank/donors/${donorId}/recent-donations`),
  configuration: () => get<BloodBankConfig>('/api/bloodbank/settings'),
  updateConfiguration: (body: BloodBankConfig) => put<BloodBankConfig>('/api/bloodbank/settings', body),
  advanceClock: (days: number) => post<BloodBankConfig>('/api/bloodbank/settings/clock/advance', { days }),
  resetClock: () => post<BloodBankConfig>('/api/bloodbank/settings/clock/reset', {}),
  createDonation: (body: Omit<Donation, 'id'>) => post<Donation>('/api/bloodbank/donations', body),
  updateDonation: (id: number, body: Pick<Donation, 'donatedOn' | 'volumeMl' | 'result'>) =>
    put<Donation>(`/api/bloodbank/donations/${id}`, body),
  units: (status?: string) =>
    get<BloodUnit[]>(`/api/bloodbank/units${status ? `?status=${encodeURIComponent(status)}` : ''}`),
  unitEvents: (id: number) => get<UnitEvent[]>(`/api/bloodbank/units/${id}/events`),
  quarantineUnit: (id: number, note: string) => post<BloodUnit>(`/api/bloodbank/units/${id}/quarantine`, { note }),
  markUnitForDiscard: (id: number, note: string) => post<BloodUnit>(`/api/bloodbank/units/${id}/mark-discard`, { note }),
  discardUnit: (id: number, note: string) => post<BloodUnit>(`/api/bloodbank/units/${id}/discard`, { note }),
  restoreUnit: (id: number, note: string) => post<BloodUnit>(`/api/bloodbank/units/${id}/restore`, { note }),
  surgeryRooms: () => get<SurgeryRoom[]>('/api/bloodbank/surgery-rooms'),
  operations: () => get<Operation[]>('/api/bloodbank/operations'),
  reservedUnits: (operationId: number) => get<BloodUnit[]>(`/api/bloodbank/operations/${operationId}/allocations`),
  closeOperation: (operationId: number, transfusedUnitIds: number[]) =>
    post<Operation>(`/api/bloodbank/operations/${operationId}/closeout`, { transfusedUnitIds }),
  createOperation: (body: Pick<Operation, 'operationCode' | 'surgeryRoomCode' | 'scheduledAt' | 'requestedBloodTypeCode' | 'requiredUnits'>) =>
    post<Operation>('/api/bloodbank/operations', body),
  updateOperation: (id: number, body: Pick<Operation, 'scheduledAt' | 'surgeryRoomCode' | 'requiredUnits'>) =>
    put<Operation>(`/api/bloodbank/operations/${id}`, body),
  cancelOperation: (id: number) => post<Operation>(`/api/bloodbank/operations/${id}/cancel`, {}),
  allocate: (operationId: number, unitId: number) =>
    post<BloodUnit>(`/api/bloodbank/operations/${operationId}/allocations`, { unitId }),
  confirmCentral: (operationId: number) =>
    post<{ confirmationCode: string; availabilityStatus: string }>(
      `/api/bloodbank/operations/${operationId}/central-confirmation`,
      {},
    ),
};

import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { Alert, Button, DatePicker, Form, Input, InputNumber, Modal, Select, Space, Table, Tabs, Tag, message } from 'antd';
import { ResourceList, type ResourceListColumn } from '@helex/ui';
import type { ColumnsType } from 'antd/es/table';
import dayjs, { type Dayjs } from 'dayjs';
import { affectedReservations, bloodTypeLabel, compatibleAvailableUnits, eligibleUnit, expiryBand, operationDate, operationTimeForPicker, remainingDays, serializeOperationTime, showOperationAllocation } from './bloodbank-presentation.mjs';
import {
  bloodBankApi,
  BloodBankApiError,
  type BloodBankConfig,
  type BloodUnit,
  type Donation,
  type Donor,
  type Operation,
  type SurgeryRoom,
  type UnitEvent,
} from '../../api-bloodbank';

const bloodTypes = ['O_NEG', 'O_POS', 'A_NEG', 'A_POS', 'B_NEG', 'B_POS', 'AB_NEG', 'AB_POS'];
const statusColors: Record<string, string> = {
  AVAILABLE: 'green',
  RESERVED: 'blue',
  TRANSFUSED: 'purple',
  QUARANTINED: 'gold',
  TO_BE_DISCARDED: 'volcano',
  DISCARDED: 'red',
};
const scheduleColors: Record<string, string> = {
  UPCOMING: 'blue',
  TODAY: 'gold',
  DELAYED: 'orange',
  EXPEDITED: 'purple',
  ON_TIME: 'green',
  CANCELLED: 'red',
};
const bandColors = { red: '#cf1322', orange: '#d46b08', yellow: '#d4b106', green: '#389e0d', expired: '#595959' };
const inventoryPriority: Record<string, number> = {
  AVAILABLE: 0,
  RESERVED: 1,
  QUARANTINED: 2,
  TO_BE_DISCARDED: 2,
  TRANSFUSED: 3,
  DISCARDED: 3,
};

function inventoryOrder(unit: BloodUnit, simulatedDate?: string): number {
  if (unit.status === 'TO_BE_DISCARDED' && simulatedDate
    && !dayjs(unit.expiresOn).isAfter(dayjs(simulatedDate), 'day')) return 3;
  return inventoryPriority[unit.status] ?? 4;
}

export const BloodBankApp = () => {
  const location = useLocation();
  const [donors, setDonors] = useState<Donor[]>([]);
  const [donations, setDonations] = useState<Donation[]>([]);
  const [units, setUnits] = useState<BloodUnit[]>([]);
  const [operations, setOperations] = useState<Operation[]>([]);
  const [surgeryRooms, setSurgeryRooms] = useState<SurgeryRoom[]>([]);
  const [config, setConfig] = useState<BloodBankConfig>();
  const [recentDonations, setRecentDonations] = useState<Donation[]>([]);
  const [events, setEvents] = useState<UnitEvent[]>([]);
  const [eventUnit, setEventUnit] = useState<string>();
  const [editingDonation, setEditingDonation] = useState<Donation>();
  const [donorSearch, setDonorSearch] = useState('');
  const [selectedDonor, setSelectedDonor] = useState<Donor | null>(null);
  const [creatingDonor, setCreatingDonor] = useState(false);
  const [allocations, setAllocations] = useState<Record<number, BloodUnit[]>>({});
  const [allocationError, setAllocationError] = useState(false);
  const [loadError, setLoadError] = useState(false);
  const [saving, setSaving] = useState(false);
  const busy = useRef(false);
  const checkingEdit = useRef(false);
  const [checking, setChecking] = useState(false);
  const reloadVersion = useRef(0);
  const [editingOperation, setEditingOperation] = useState<Operation>();
  const [futureCompletionOperation, setFutureCompletionOperation] = useState<Operation>();
  const [closingOperation, setClosingOperation] = useState<Operation>();
  const [quarantineRequest, setQuarantineRequest] = useState<{ unit: BloodUnit; operation: Operation }>();
  const [replacementUnitId, setReplacementUnitId] = useState<number>();
  const [reservedUnits, setReservedUnits] = useState<BloodUnit[]>([]);
  const [loading, setLoading] = useState(false);
  const [messageApi, contextHolder] = message.useMessage();
  const [donorForm] = Form.useForm();
  const [donationEditForm] = Form.useForm();
  const [donationForm] = Form.useForm();
  const [operationForm] = Form.useForm();
  const [operationEditForm] = Form.useForm();
  const [configForm] = Form.useForm();
  const [closeoutForm] = Form.useForm();
  const proposedDate = Form.useWatch('scheduledAt', operationEditForm) as Dayjs | undefined;

  const reload = useCallback(async () => {
    const version = ++reloadVersion.current;
    setLoading(true);
    try {
      const [d, dn, u, o, rooms, settings] = await Promise.all([
        bloodBankApi.donors(),
        bloodBankApi.donations(),
        bloodBankApi.units(),
        bloodBankApi.operations(),
        bloodBankApi.surgeryRooms(),
        bloodBankApi.configuration(),
      ]);
      const results = await Promise.allSettled(o.filter((op) => op.status === 'PLANNED').map(async (op) => [op.id, await bloodBankApi.reservedUnits(op.id)] as const));
      if (version !== reloadVersion.current) return;
      setAllocations(Object.fromEntries(results.flatMap((result) => result.status === 'fulfilled' ? [result.value] : [])));
      setAllocationError(results.some((result) => result.status === 'rejected'));
      setLoadError(false);
      setDonors(d);
      setDonations(dn);
      setUnits(u);
      setOperations(o);
      setSurgeryRooms(rooms);
      setConfig(settings);
      configForm.setFieldsValue({ ...settings, simulatedDate: dayjs(settings.simulatedDate) });
    } catch (error) {
      if (version !== reloadVersion.current) return;
      setLoadError(true);
      setAllocations({});
      messageApi.error(error instanceof Error ? error.message : 'Could not load blood-bank data');
    } finally {
      if (version === reloadVersion.current) setLoading(false);
    }
  }, [configForm, messageApi]);

  useEffect(() => { void reload(); }, [reload]);

  const action = async (work: () => Promise<unknown>, success: string): Promise<boolean> => {
    if (busy.current) return false;
    busy.current = true;
    setSaving(true);
    try {
      await work();
      messageApi.success(success);
      await reload();
      return true;
    } catch (error) {
      messageApi.error(error instanceof Error ? error.message : 'Request failed');
      await reload();
      return false;
    } finally {
      busy.current = false;
      setSaving(false);
    }
  };

  const createDonor = async (values: Pick<Donor, 'donorCode' | 'displayName' | 'bloodTypeCode'>) => {
    if (busy.current) return;
    busy.current = true;
    setSaving(true);
    try {
      await bloodBankApi.createDonor(values);
      messageApi.success('Fictional donor created');
      setCreatingDonor(false);
      donorForm.resetFields();
      await reload();
    } catch (error) {
      if (error instanceof BloodBankApiError && error.status === 409) {
        try {
          const existing = await bloodBankApi.donorByCode(values.donorCode);
          if (existing.sysStatus === 'C') {
            Modal.confirm({ title: 'Reactivate the original donor?', content: `This code belongs to ${existing.displayName}. Reactivation preserves their donation history and cooldown; it does not create another record.`, okText: 'Reactivate', onOk: async () => {
              try {
                await bloodBankApi.reactivateDonor(existing.id);
                messageApi.success('Original donor reactivated');
                setCreatingDonor(false);
                donorForm.resetFields();
                await reload();
              } catch (reactivationError) {
                messageApi.error(reactivationError instanceof Error ? reactivationError.message : 'Reactivation failed');
                throw reactivationError;
              }
            } });
          } else messageApi.error(error.message);
        } catch (lookupError) { messageApi.error(lookupError instanceof Error ? lookupError.message : 'Could not check donor code'); }
      } else messageApi.error(error instanceof Error ? error.message : 'Could not create donor');
    } finally { busy.current = false; setSaving(false); }
  };

  const showCentralConfirmation = async (operation: Operation) => {
    try {
      const result = await bloodBankApi.confirmCentral(operation.id);
      Modal.info({ title: 'Mock central authority response', content: `Confirmation: ${result.confirmationCode}; availability: ${result.availabilityStatus}. This is fictional and does not check real stock.` });
    } catch (error) {
      messageApi.error(error instanceof Error ? error.message : 'Central authority request failed');
    }
  };

  const showEvents = async (unit: BloodUnit) => {
    try {
      setEvents(await bloodBankApi.unitEvents(unit.id));
      setEventUnit(unit.unitCode);
    } catch (error) {
      messageApi.error(error instanceof Error ? error.message : 'Could not load unit history');
    }
  };

  const showRecentDonations = async (donorId: number) => {
    try {
      setRecentDonations(await bloodBankApi.recentDonations(donorId));
    } catch (error) {
      messageApi.error(error instanceof Error ? error.message : 'Could not check recent donations');
    }
  };

  const showCloseout = async (operation: Operation) => {
    try {
      const reserved = await bloodBankApi.reservedUnits(operation.id);
      setReservedUnits(reserved);
      closeoutForm.resetFields();
      closeoutForm.setFieldsValue({ transfusedUnitIds: [] });
      setClosingOperation(operation);
    } catch (error) {
      messageApi.error(error instanceof Error ? error.message : 'Could not load reserved units');
    }
  };

  const editOperation = (operation: Operation) => {
    setEditingOperation(operation);
    operationEditForm.setFieldsValue({
      scheduledAt: operationTimeForPicker(operation.scheduledAt),
      surgeryRoomCode: operation.surgeryRoomCode,
      requiredUnits: operation.requiredUnits,
    });
  };

  const requestCompletion = (operation: Operation) => {
    if (config && operationDate(operation.scheduledAt) > config.simulatedDate) {
      setFutureCompletionOperation(operation);
      return;
    }
    void showCloseout(operation);
  };

  const showQuarantine = async (unit: BloodUnit) => {
    if (unit.status === 'AVAILABLE') {
      await action(() => bloodBankApi.quarantineUnit(unit.id, 'Condition review'), 'Unit quarantined');
      return;
    }
    try {
      const allocations = await Promise.all(operations
        .filter((operation) => operation.status === 'PLANNED' && (operation.allocatedUnits ?? 0) > 0)
        .map(async (operation) => ({ operation, units: await bloodBankApi.reservedUnits(operation.id) })));
      const match = allocations.find(({ units }) => units.some((allocated) => allocated.id === unit.id));
      if (!match) throw new Error('Could not identify the scheduled operation for this reserved unit');
      setReplacementUnitId(undefined);
      setQuarantineRequest({ unit, operation: match.operation });
    } catch (error) {
      messageApi.error(error instanceof Error ? error.message : 'Could not load the scheduled operation');
    }
  };

  const confirmScheduledQuarantine = async () => {
    if (!quarantineRequest || busy.current) return;
    busy.current = true;
    setSaving(true);
    let quarantined = false;
    try {
      await bloodBankApi.quarantineUnit(quarantineRequest.unit.id, 'Condition review');
      quarantined = true;
      if (replacementUnitId !== undefined) {
        await bloodBankApi.allocate(quarantineRequest.operation.id, replacementUnitId);
        messageApi.success('Unit quarantined and compatible replacement reserved');
      } else {
        messageApi.warning('Unit quarantined. The operation has a unit gap; allocate a replacement.');
      }
    } catch (error) {
      const detail = error instanceof Error ? error.message : 'Request failed';
      messageApi.error(quarantined ? `Unit quarantined, but replacement failed: ${detail}` : detail);
    } finally {
      if (quarantined) setQuarantineRequest(undefined);
      await reload();
      busy.current = false;
      setSaving(false);
    }
  };

  const donorColumns: ResourceListColumn<Donor>[] = [
    { key: 'donorCode', title: 'Donor code', dataIndex: 'donorCode', locked: true, render: (code: string, donor: Donor) => <Link onClick={(event) => event.stopPropagation()} to={`/bloodbank/donors/${donor.id}`}>{code}</Link> },
    { key: 'displayName', title: 'Fictional name', dataIndex: 'displayName' },
    { key: 'bloodTypeCode', title: 'Blood type', dataIndex: 'bloodTypeCode', render: (v: string) => <Tag>{bloodTypeLabel(v)}</Tag> },
    { key: 'lastDonationDate', title: 'Last recorded donation', dataIndex: 'lastDonationDate', render: (v: string | null) => v ?? 'Never' },
    { key: 'cooldownDaysRemaining', title: 'Cooldown', dataIndex: 'cooldownDaysRemaining', render: (days: number) => `${days ?? 0} days` },
  ];
  const donationColumns: ColumnsType<Donation> = [
    { title: 'Date', dataIndex: 'donatedOn' },
    { title: 'Donor', dataIndex: 'donorId', render: (id: number) => donors.find((d) => d.id === id)?.displayName ?? `#${id}` },
    { title: 'Volume (mL)', dataIndex: 'volumeMl' },
    { title: 'Result', dataIndex: 'result', render: (v: string) => <Tag color={v === 'ACCEPTED' ? 'green' : v === 'LOW_VOLUME' ? 'orange' : 'red'}>{v}</Tag> },
    { title: 'Correction', render: (_: unknown, row: Donation) => <Button onClick={() => { setEditingDonation(row); donationEditForm.setFieldsValue({ donatedOn: dayjs(row.donatedOn), volumeMl: row.volumeMl, result: row.result === 'LOW_VOLUME' ? 'ACCEPTED' : row.result }); }}>Edit</Button> },
  ];
  const unitColumns: ColumnsType<BloodUnit> = [
    { title: 'Unit code', dataIndex: 'unitCode' },
    { title: 'Blood type', dataIndex: 'bloodTypeCode', render: (v: string) => <Tag>{bloodTypeLabel(v)}</Tag> },
    { title: 'Status', dataIndex: 'status', render: (v: string, row: BloodUnit) => (
      <Space>
        <Tag color={statusColors[v]}>{v}</Tag>
        {v === 'TO_BE_DISCARDED' && config && !dayjs(row.expiresOn).isAfter(dayjs(config.simulatedDate), 'day')
          && <Tag color="orange">Expired</Tag>}
      </Space>
    ) },
    { title: 'Expires', dataIndex: 'expiresOn' },
    { title: 'Remaining', render: (_: unknown, row: BloodUnit) => config ? expiryIndicator(row, config.simulatedDate, config.shelfLifeDays) : 'Loading...' },
    { title: 'Handling history', render: (_: unknown, row: BloodUnit) => <Button onClick={() => void showEvents(row)}>View history</Button> },
    { title: 'Actions', render: (_: unknown, row: BloodUnit) => (
      <Space wrap>
        {(row.status === 'AVAILABLE' || row.status === 'RESERVED') && <Button onClick={() => void showQuarantine(row)}>Quarantine</Button>}
        {row.status === 'QUARANTINED' && <Button onClick={() => void action(() => bloodBankApi.markUnitForDiscard(row.id, 'Disposal approved'), 'Unit marked to be discarded')}>Mark for discard</Button>}
        {row.status === 'TO_BE_DISCARDED' && <Button danger disabled={saving} onClick={() => Modal.confirm({ title: `Physically discard ${row.unitCode}?`, content: 'This action is irreversible and cannot be undone. The unit cannot be restored.', okText: 'Confirm irreversible discard', okButtonProps: { danger: true }, onOk: async () => { if (!await action(() => bloodBankApi.discardUnit(row.id, 'Physical disposal confirmed'), 'Disposal recorded')) throw new Error('Discard failed'); } })}>Confirm discard</Button>}
        {(row.status === 'QUARANTINED' || row.status === 'TO_BE_DISCARDED')
          && config && dayjs(row.expiresOn).isAfter(dayjs(config.simulatedDate), 'day')
          && <Button onClick={() => void action(() => bloodBankApi.restoreUnit(row.id, 'Unit cleared after review'), 'Unit released to available inventory')}>{row.status === 'QUARANTINED' ? 'Release from quarantine' : 'Restore'}</Button>}
      </Space>
    ) },
  ];
  const operationColumns: ColumnsType<Operation> = [
    { title: 'Procedure', dataIndex: 'operationCode' },
    { title: 'Surgery room', dataIndex: 'surgeryRoomCode', render: (code: string) => surgeryRooms.find((room) => room.code === code)?.name ?? code },
    { title: 'Scheduled (UTC)', dataIndex: 'scheduledAt', render: (v: string) => operationTimeForPicker(v).format('YYYY-MM-DD HH:mm') },
    { title: 'Days from today', dataIndex: 'daysFromToday', render: (days: number) => <Tag color={days === 0 ? 'gold' : days > 0 ? 'blue' : 'default'}>{days > 0 ? `+${days}` : days}</Tag> },
    { title: 'Requested type', dataIndex: 'requestedBloodTypeCode', render: (v: string) => <Tag>{bloodTypeLabel(v)}</Tag> },
    { title: 'Timing', dataIndex: 'scheduleAssessment', render: (v: string) => <Tag color={scheduleColors[v]}>{v}</Tag> },
    { title: 'Units', render: (_: unknown, row: Operation) => showOperationAllocation(row) ? (
      allocations[row.id] && config ? <Space wrap>
        {Array.from({ length: row.requiredUnits }, (_, index) => {
          const unit = allocations[row.id][index];
          const days = unit ? remainingDays(unit.expiresOn, operationDate(row.scheduledAt)) : 0;
          const band = unit ? expiryBand(days, config.shelfLifeDays) : undefined;
          const label = unit ? `${unit.unitCode}: ${days} days remaining, ${band}` : 'Unallocated';
          return <span key={index} role="img" aria-label={label} title={label} style={{ display: 'inline-block', width: 16, height: 18, border: '1px solid black', backgroundColor: band ? bandColors[band] : 'transparent' }} />;
        })}
        <span>{Math.max(0, row.requiredUnits - allocations[row.id].length)} short</span>
      </Space> : <span>Reservations unavailable</span>
    ) : null },
    { title: 'Status', dataIndex: 'status' },
    { title: 'Allocation', render: (_: unknown, row: Operation) => showOperationAllocation(row) ? (
      <Space>
        <Select
          placeholder="Available compatible unit"
          style={{ width: 290 }}
          disabled={!config || loading || saving || !allocations[row.id]}
          value={undefined}
          options={compatibleAvailableUnits(units, row.requestedBloodTypeCode).map((u) => ({
            value: u.id,
            label: config ? <Space>{expiryIndicator(u, operationDate(row.scheduledAt), config.shelfLifeDays)} {u.unitCode} - {bloodTypeLabel(u.bloodTypeCode)}</Space> : u.unitCode,
            disabled: !config || !eligibleUnit(u, row, config.simulatedDate),
          }))}
          onChange={(unitId: number) => void action(() => bloodBankApi.allocate(row.id, unitId), 'Unit reserved')}
        />
        <Select
          aria-label={`Remove assigned unit from ${row.operationCode}`}
          placeholder="Remove assigned unit"
          style={{ width: 200 }}
          disabled={loading || saving || !allocations[row.id]?.length}
          value={undefined}
          options={(allocations[row.id] ?? []).map((unit) => ({ value: unit.id, label: `${unit.unitCode} - ${bloodTypeLabel(unit.bloodTypeCode)}` }))}
          onChange={(unitId: number) => void action(() => bloodBankApi.releaseAllocation(row.id, unitId), 'Unit released; procedure may have a shortage')}
        />
        <Button onClick={() => void showCentralConfirmation(row)}>Mock central authority check</Button>
        <>
          <Button disabled={loading || saving || !allocations[row.id]} onClick={() => editOperation(row)}>Edit</Button>
          <Button danger onClick={() => Modal.confirm({
            title: `Cancel ${row.operationCode}?`,
            content: 'Active reservations will be released. Expired units will remain pending disposal.',
            okText: 'Cancel procedure',
            cancelText: 'Keep planned',
            onOk: () => action(() => bloodBankApi.cancelOperation(row.id), 'Operation cancelled'),
          })}>Cancel</Button>
          <Button onClick={() => requestCompletion(row)}>Complete operation</Button>
        </>
      </Space>
    ) : null },
  ];

  const activeTab = location.pathname.endsWith('/settings') ? 'settings'
    : location.pathname.endsWith('/donors') ? 'donors'
    : location.pathname.endsWith('/donations') ? 'donations'
    : location.pathname.endsWith('/operations') ? 'operations' : 'units';

  return (
    <main style={{ maxWidth: 1400, margin: '24px auto', padding: '0 20px' }}>
      {contextHolder}
      <h1>Blood bank · fictional local demonstration</h1>
      <style>{'.operation-today > td { background: #e6f4ff !important; box-shadow: inset 0 1px 5px rgba(22, 119, 255, 0.18); }'}</style>
      <Alert type="info" showIcon message="All records are fictional demo data. No live medical or donor system is connected." style={{ marginBottom: 20 }} />
      {loadError && <Alert type="error" showIcon message="Data could not be refreshed; displayed records may be stale." action={<Button onClick={() => void reload()}>Retry</Button>} />}
      {allocationError && <Alert type="error" showIcon message="Some procedure reservations could not be loaded." action={<Button onClick={() => void reload()}>Retry</Button>} />}
      <Tabs activeKey={activeTab} items={[
        { key: 'units', label: <Link to="/bloodbank/units">Inventory</Link>, children: <Table rowKey="id" pagination={{ pageSize: config?.rowsPerPage ?? 10, showSizeChanger: false }} loading={loading} dataSource={[...units].sort((a, b) => inventoryOrder(a, config?.simulatedDate) - inventoryOrder(b, config?.simulatedDate) || a.unitCode.localeCompare(b.unitCode))} columns={unitColumns} /> },
        { key: 'operations', label: <Link to="/bloodbank/operations">Operations</Link>, children: <>
          <p>Procedure dates and times are entered and displayed in UTC.</p>
          <Form form={operationForm} layout="inline" onFinish={(values) => void action(() => bloodBankApi.createOperation({ ...values, scheduledAt: serializeOperationTime(values.scheduledAt as Dayjs) }), 'Operation scheduled')} style={{ marginBottom: 16 }}>
            <Form.Item name="operationCode" rules={[{ required: true }]}><Input placeholder="Procedure code" /></Form.Item>
            <Form.Item name="surgeryRoomCode" rules={[{ required: true }]}><Select placeholder="Surgery room" style={{ width: 180 }} options={surgeryRooms.map((room) => ({ value: room.code, label: room.name }))} /></Form.Item>
            <Form.Item name="scheduledAt" rules={[{ required: true }]}><DatePicker showTime inputReadOnly defaultPickerValue={operationTimeForPicker(new Date().toISOString())} placeholder="Scheduled time (UTC)" /></Form.Item>
            <Form.Item name="requestedBloodTypeCode" rules={[{ required: true }]}><Select placeholder="Blood type" style={{ width: 120 }} options={bloodTypes.map((v) => ({ value: v, label: bloodTypeLabel(v) }))} /></Form.Item>
            <Form.Item name="requiredUnits" rules={[{ required: true }]}><InputNumber min={1} max={10} placeholder="Units" /></Form.Item>
            <Button type="primary" htmlType="submit">Schedule operation</Button>
          </Form>
          <Table rowKey="id" pagination={{ pageSize: config?.rowsPerPage ?? 10, showSizeChanger: false }} loading={loading} dataSource={operations} columns={operationColumns} rowClassName={(row) => row.daysFromToday === 0 ? 'operation-today' : ''} />
        </> },
        { key: 'donations', label: <Link to="/bloodbank/donations">Donations</Link>, children: <>
          <Form form={donationForm} layout="inline" onFinish={(values) => void action(() => bloodBankApi.createDonation({ donorId: values.donorId, donatedOn: (values.donatedOn as Dayjs).format('YYYY-MM-DD'), volumeMl: values.volumeMl, result: values.result }), 'Donation recorded')} style={{ marginBottom: 16 }}>
            <Form.Item name="donorId" rules={[{ required: true }]}><Select placeholder="Fictional donor" style={{ width: 200 }} options={donors.filter((d) => d.sysStatus === 'A').map((d) => ({ value: d.id, label: `${d.displayName} · ${bloodTypeLabel(d.bloodTypeCode)}` }))} onChange={(id: number) => void showRecentDonations(id)} /></Form.Item>
            <Form.Item name="donatedOn" rules={[{ required: true }]}><DatePicker disabledDate={(date) => Boolean(config && date.isAfter(dayjs(config.simulatedDate), 'day'))} /></Form.Item>
            <Form.Item name="volumeMl" rules={[{ required: true }]}><InputNumber min={1} max={config?.maximumDonationMl ?? 550} placeholder="mL" /></Form.Item>
            <Form.Item name="result" rules={[{ required: true }]}><Select placeholder="Result" style={{ width: 130 }} options={[{ value: 'ACCEPTED' }, { value: 'REJECTED' }]} /></Form.Item>
            <Button type="primary" htmlType="submit">Record donation</Button>
          </Form>
          {recentDonations.length > 0 && <Alert
            type="warning"
            showIcon
            message="Recent donation found. Review the record; a new attempt may be blocked until the donor cooldown ends."
            description={<Space direction="vertical">
              {recentDonations.map((record) => <Space key={record.id}>
                <span>{record.donatedOn} · {record.volumeMl} mL · {record.result}</span>
                <Button size="small" onClick={() => {
                  setEditingDonation(record);
                  donationEditForm.setFieldsValue({ donatedOn: dayjs(record.donatedOn), volumeMl: record.volumeMl, result: record.result === 'LOW_VOLUME' ? 'ACCEPTED' : record.result });
                  setRecentDonations([]);
                }}>Edit this donation</Button>
              </Space>)}
              <Button size="small" onClick={() => setRecentDonations([])}>Continue as a new donation</Button>
            </Space>}
            style={{ marginBottom: 16 }}
          />}
          {config && <Alert type="info" message={`Every recorded donation attempt starts a ${config.cooldownDays}-day cooldown. Collections below ${config.minimumDonationMl} mL are recorded as low volume and discarded.`} style={{ marginBottom: 16 }} />}
          <Table rowKey="id" pagination={{ pageSize: config?.rowsPerPage ?? 10, showSizeChanger: false }} loading={loading} dataSource={donations} columns={donationColumns} />
        </> },
        { key: 'donors', label: <Link to="/bloodbank/donors">Donors</Link>, children: <ResourceList<Donor>
          embedded title="Donors" rowKey="id" loading={loading} columns={donorColumns}
          dataSource={donors.filter((d) => d.sysStatus === 'A' && `${d.donorCode} ${d.displayName}`.toLowerCase().includes(donorSearch.toLowerCase()))}
          pagination={{ pageSize: config?.rowsPerPage ?? 10, showSizeChanger: false }}
          search={{ value: donorSearch, onChange: setDonorSearch, placeholder: 'Donor code or name' }}
          actions={<Button type="primary" onClick={() => setCreatingDonor(true)}>Add fictional donor</Button>}
          detailView={{ selectedRecord: selectedDonor, onSelectedRecordChange: setSelectedDonor, title: 'Donor', render: (donor) => <div><b>{donor.displayName}</b><p>{donor.donorCode} · {bloodTypeLabel(donor.bloodTypeCode)}</p><p>Cooldown: {donor.cooldownDaysRemaining} days</p></div> }} /> },
        { key: 'settings', label: <Link to="/bloodbank/settings">Settings & clock</Link>, children: <>
          <Alert type="info" showIcon message="Presenter controls apply immediately and are stored in the local database." style={{ marginBottom: 16 }} />
          {config && <Form form={configForm} layout="vertical" onFinish={(values) => void action(() => bloodBankApi.updateConfiguration({
            shelfLifeDays: values.shelfLifeDays,
            minimumDonationMl: values.minimumDonationMl,
            maximumDonationMl: values.maximumDonationMl,
            cooldownDays: values.cooldownDays,
            recentDonationWarningDays: values.recentDonationWarningDays,
            rowsPerPage: values.rowsPerPage,
            simulatedDate: (values.simulatedDate as Dayjs).format('YYYY-MM-DD'),
          }), 'Settings saved')} style={{ maxWidth: 480 }}>
            <Form.Item name="shelfLifeDays" label="Shelf life (days)" rules={[{ required: true }]}><InputNumber min={1} max={365} /></Form.Item>
            <Form.Item name="minimumDonationMl" label="Minimum collection (mL)" rules={[{ required: true }]}><InputNumber min={1} max={2000} /></Form.Item>
            <Form.Item name="maximumDonationMl" label="Maximum collection (mL)" rules={[{ required: true }]}><InputNumber min={1} max={2000} /></Form.Item>
            <Form.Item name="cooldownDays" label="Donation-attempt cooldown (days)" rules={[{ required: true }]}><InputNumber min={1} max={365} /></Form.Item>
            <Form.Item name="recentDonationWarningDays" label="Recent donation warning window (days)" rules={[{ required: true }]}><InputNumber min={1} max={365} /></Form.Item>
            <Form.Item name="rowsPerPage" label="Rows per page (all tables)" rules={[{ required: true, type: 'number', min: 1, max: 100 }]}><InputNumber min={1} max={100} precision={0} /></Form.Item>
            <Form.Item name="simulatedDate" label="Simulated current date" rules={[{ required: true }]}><DatePicker /></Form.Item>
            <Button type="primary" htmlType="submit">Save settings</Button>
          </Form>}
          {config && <Space style={{ marginTop: 16 }}>
            <span>Simulated date: {config.simulatedDate}</span>
            <Button onClick={() => void action(() => bloodBankApi.advanceClock(1), 'Clock advanced by one day')}>Advance 1 day</Button>
            <Button onClick={() => void action(() => bloodBankApi.advanceClock(30), 'Clock advanced by 30 days')}>Advance 30 days</Button>
            <Button onClick={() => void action(() => bloodBankApi.resetClock(), 'Clock reset to today')}>Reset to today</Button>
          </Space>}
          <div style={{ marginTop: 32 }}>
            <Button type="primary" danger size="large" disabled={saving} onClick={() => Modal.confirm({
              title: 'Permanently reset all Blood Bank data?',
              content: 'This permanently deletes every Blood Bank record and history, including records you entered, and replaces them with demo data. Other settings and the simulated date remain unchanged; shelf life resets to 40 days. This cannot be undone.',
              okText: 'Delete all records and reset',
              okButtonProps: { danger: true },
              cancelText: 'Keep my data',
              onOk: async () => { if (!await action(() => bloodBankApi.resetDemo(), 'Demo data reset')) throw new Error('Reset failed'); },
            })}>RESET ALL BLOOD BANK DATA</Button>
          </div>
        </> },
      ]} />
      <Modal title={`Handling history · ${eventUnit ?? ''}`} open={!!eventUnit} onCancel={() => setEventUnit(undefined)} footer={null}>
        <Table<UnitEvent> rowKey="id" dataSource={events} pagination={{ pageSize: config?.rowsPerPage ?? 10, showSizeChanger: false }} columns={[
          { title: 'Event', dataIndex: 'eventType' },
          { title: 'When', dataIndex: 'occurredAt', render: (v: string) => dayjs(v).format('YYYY-MM-DD HH:mm:ss') },
          { title: 'Note', dataIndex: 'note' },
        ]} />
      </Modal>
      <Modal
        title="Quarantine scheduled unit"
        open={!!quarantineRequest}
        onCancel={() => setQuarantineRequest(undefined)}
        onOk={() => void confirmScheduledQuarantine()}
        confirmLoading={saving}
        okText={replacementUnitId === undefined ? 'Quarantine without replacement' : 'Quarantine and replace'}
      >
        {quarantineRequest && <Space direction="vertical" style={{ width: '100%' }}>
          <Alert
            type="warning"
            showIcon
            message={`This unit was scheduled for a ${bloodTypeLabel(quarantineRequest.operation.requestedBloodTypeCode)} patient on ${operationDate(quarantineRequest.operation.scheduledAt)}.`}
            description="Quarantine and replacement are separate requests. A replacement can fail after quarantine; the operation will then have a shortage."
          />
          <Select
            allowClear
            placeholder="Compatible available replacement (optional)"
            style={{ width: '100%' }}
            value={replacementUnitId}
            onChange={(value: number | undefined) => setReplacementUnitId(value)}
            options={compatibleAvailableUnits(units, quarantineRequest.operation.requestedBloodTypeCode).map((candidate) => ({ value: candidate.id, disabled: !config || !eligibleUnit(candidate, quarantineRequest.operation, config.simulatedDate), label: config ? <Space>{expiryIndicator(candidate, operationDate(quarantineRequest.operation.scheduledAt), config.shelfLifeDays)} {candidate.unitCode} - {bloodTypeLabel(candidate.bloodTypeCode)}</Space> : candidate.unitCode }))}
          />
        </Space>}
      </Modal>
      <Modal title="Edit procedure time slot" open={!!editingOperation} onCancel={() => setEditingOperation(undefined)} onOk={() => operationEditForm.submit()} confirmLoading={saving || checking}>
        <Form form={operationEditForm} layout="vertical" onFinish={async (values) => {
          if (!editingOperation || busy.current || checkingEdit.current) return;
          checkingEdit.current = true;
          setChecking(true);
          const operation = editingOperation;
          const scheduledAt = serializeOperationTime(values.scheduledAt as Dayjs);
          try {
            const current = await bloodBankApi.reservedUnits(operation.id);
            setAllocations((previous) => ({ ...previous, [operation.id]: current }));
            const affected = affectedReservations(current, scheduledAt);
            const save = async () => {
              const ok = await action(() => bloodBankApi.updateOperation(operation.id, { scheduledAt, surgeryRoomCode: values.surgeryRoomCode, requiredUnits: values.requiredUnits }), 'Procedure updated; check shortages and allocate replacements separately if needed');
              if (ok) setEditingOperation(undefined);
              else throw new Error('Procedure update failed');
            };
            if (scheduledAt !== serializeOperationTime(operationTimeForPicker(operation.scheduledAt))) Modal.confirm({
              title: 'Confirm rescheduling',
              content: `Units currently expiring on or before the proposed date: ${affected.length ? affected.map((unit) => unit.unitCode).join(', ') : 'none'}. Reservations may change concurrently; saving releases any invalid reservations and may leave a shortage. Allocate replacements separately afterwards.`,
              okText: 'Save procedure', onOk: save,
            });
            else await save();
          } catch (error) { messageApi.error(error instanceof Error ? error.message : 'Could not load reservations'); }
          finally { checkingEdit.current = false; setChecking(false); }
        }}>
          <Form.Item name="scheduledAt" label="Scheduled time (UTC)" rules={[{ required: true }]}><DatePicker showTime inputReadOnly defaultPickerValue={operationTimeForPicker(new Date().toISOString())} /></Form.Item>
          <Form.Item name="surgeryRoomCode" label="Surgery room" rules={[{ required: true }]}><Select options={surgeryRooms.map((room) => ({ value: room.code, label: room.name }))} /></Form.Item>
          <Form.Item name="requiredUnits" label="Required units" rules={[{ required: true }]}><InputNumber min={1} max={10} /></Form.Item>
          {editingOperation && proposedDate && config && (() => {
            const affected = affectedReservations(allocations[editingOperation.id] ?? [], serializeOperationTime(proposedDate));
            const proposed = { ...editingOperation, scheduledAt: serializeOperationTime(proposedDate) };
            const replacements = units.filter((unit) => eligibleUnit(unit, proposed, config.simulatedDate));
            return affected.length > 0 ? <Alert type="warning" showIcon message={`Reservations to release: ${affected.map((unit) => unit.unitCode).join(', ')}`} description={<><p>Saving releases these units. Replacements must be allocated separately; availability may change.</p><p>Currently eligible replacements: {replacements.length ? replacements.map((unit) => `${unit.unitCode} (${bloodTypeLabel(unit.bloodTypeCode)}, ${remainingDays(unit.expiresOn, operationDate(proposed.scheduledAt))} days)`).join(', ') : 'None'}</p></>} /> : null;
          })()}
          <Alert type="info" message="Procedure code and requested blood type cannot be changed. Required units cannot be less than remaining active reservations." />
        </Form>
      </Modal>
      <Modal
        title={`Complete ${futureCompletionOperation?.operationCode ?? 'procedure'}?`}
        open={!!futureCompletionOperation}
        onCancel={() => setFutureCompletionOperation(undefined)}
        footer={[
          <Button key="keep" onClick={() => setFutureCompletionOperation(undefined)}>Keep planned</Button>,
          <Button key="edit" type="primary" onClick={() => {
            if (futureCompletionOperation) editOperation(futureCompletionOperation);
            setFutureCompletionOperation(undefined);
          }}>Edit time slot</Button>,
          <Button key="cancel" danger onClick={() => {
            if (futureCompletionOperation) void action(() => bloodBankApi.cancelOperation(futureCompletionOperation.id), 'Operation cancelled');
            setFutureCompletionOperation(undefined);
          }}>Cancel procedure</Button>,
        ]}
      >
        <Alert type="warning" showIcon message="This procedure is scheduled for a future date." description="To complete it, edit its time slot to today or a past date. Otherwise, cancel the procedure." />
      </Modal>
      <Modal title="Add fictional donor" open={creatingDonor} onCancel={() => setCreatingDonor(false)} onOk={() => donorForm.submit()} confirmLoading={saving}>
        <Form form={donorForm} layout="vertical" onFinish={(values) => void createDonor(values)}>
          <Form.Item name="donorCode" label="Donor code" rules={[{ required: true, whitespace: true, max: 50 }]}><Input /></Form.Item>
          <Form.Item name="displayName" label="Fictional name" rules={[{ required: true, whitespace: true, max: 255 }]}><Input /></Form.Item>
          <Form.Item name="bloodTypeCode" label="Blood type" rules={[{ required: true }]}><Select options={bloodTypes.map((v) => ({ value: v, label: bloodTypeLabel(v) }))} /></Form.Item>
        </Form>
      </Modal>
      <Modal title="Correct donation record" open={!!editingDonation} onCancel={() => setEditingDonation(undefined)} onOk={() => donationEditForm.submit()} confirmLoading={saving} footer={(_, { CancelBtn, OkBtn }) => <Space><Button danger disabled={saving} onClick={() => Modal.confirm({ title: 'Void this donation?', content: 'This is irreversible. The donation and its unit will disappear from ordinary lists, but the audit history is preserved. Reserved, physically discarded, or transfused units cannot be voided.', okText: 'Confirm irreversible void', okButtonProps: { danger: true }, onOk: async () => { if (editingDonation && await action(() => bloodBankApi.voidDonation(editingDonation.id), 'Donation voided; audit history retained')) setEditingDonation(undefined); else throw new Error('Void failed'); } })}>Void donation</Button><CancelBtn /><OkBtn /></Space>}>
        <Form form={donationEditForm} layout="vertical" onFinish={(values) => {
          if (!editingDonation) return;
          void action(() => bloodBankApi.updateDonation(editingDonation.id, {
            donatedOn: (values.donatedOn as Dayjs).format('YYYY-MM-DD'),
            volumeMl: values.volumeMl,
            result: values.result,
          }), 'Donation corrected').then((ok) => { if (ok) setEditingDonation(undefined); });
        }}>
          <Form.Item name="donatedOn" label="Donation date" rules={[{ required: true }]}><DatePicker disabledDate={(date) => Boolean(config && date.isAfter(dayjs(config.simulatedDate), 'day'))} /></Form.Item>
          <Form.Item name="volumeMl" label="Volume (mL)" rules={[{ required: true }]}><InputNumber min={1} max={config?.maximumDonationMl ?? 550} /></Form.Item>
          <Form.Item name="result" label="Result" rules={[{ required: true }]}><Select options={[{ value: 'ACCEPTED' }, { value: 'REJECTED' }]} /></Form.Item>
          <Alert type="warning" message="The donor identity cannot be changed. If the unit is reserved or transfused, changing the result to rejected is refused. A below-minimum volume is recorded as low volume." />
        </Form>
      </Modal>
      <Modal title={`Complete ${closingOperation?.operationCode ?? 'operation'}`} open={!!closingOperation} onCancel={() => setClosingOperation(undefined)} onOk={() => closeoutForm.submit()}>
        <Form form={closeoutForm} layout="vertical" onFinish={async (values) => {
          if (!closingOperation) return;
          try {
            await bloodBankApi.closeOperation(closingOperation.id, values.transfusedUnitIds ?? []);
            messageApi.success('Operation completed; unused units returned when still valid');
            setClosingOperation(undefined);
            await reload();
          } catch (error) {
            messageApi.error(error instanceof Error ? error.message : 'Could not close operation');
          }
        }}>
          <Alert type="info" message="Select the units actually transfused. Unselected reservations return to inventory when unexpired; expired units move to pending disposal." style={{ marginBottom: 16 }} />
          <Form.Item name="transfusedUnitIds" label="Units transfused">
            <Select mode="multiple" options={reservedUnits.map((unit) => ({ value: unit.id, label: `${unit.unitCode} · ${bloodTypeLabel(unit.bloodTypeCode)}` }))} />
          </Form.Item>
        </Form>
      </Modal>
      {config && <footer
        aria-label="Current simulated date"
        style={{
          position: 'fixed',
          right: 16,
          bottom: 8,
          zIndex: 900,
          padding: '12px 18px',
          background: '#fff',
          border: '1px solid #d9d9d9',
          borderRadius: 4,
          fontSize: 18,
          fontWeight: 600,
        }}
      >
        Current app date: {config.simulatedDate}
      </footer>}
    </main>
  );
};

function expiryIndicator(unit: BloodUnit, referenceDate: string, shelfLife: number) {
  const days = remainingDays(unit.expiresOn, referenceDate);
  const band = expiryBand(days, shelfLife);
  const text = days <= 0 ? `Expired (${days} days)` : `${days} days - ${band}`;
  return <span title={`${text} remaining`}><span aria-hidden="true" style={{ display: 'inline-block', width: 12, height: 12, border: '1px solid black', backgroundColor: bandColors[band], marginRight: 5 }} />{text}</span>;
}

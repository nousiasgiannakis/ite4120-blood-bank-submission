import { useCallback, useEffect, useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { Alert, Button, DatePicker, Form, Input, InputNumber, Modal, Select, Space, Table, Tabs, Tag, message } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import dayjs, { type Dayjs } from 'dayjs';
import { bloodTypeLabel, operationUnitSlots, showOperationAllocation } from './bloodbank-presentation.mjs';
import {
  bloodBankApi,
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
  const [editingOperation, setEditingOperation] = useState<Operation>();
  const [futureCompletionOperation, setFutureCompletionOperation] = useState<Operation>();
  const [closingOperation, setClosingOperation] = useState<Operation>();
  const [quarantineRequest, setQuarantineRequest] = useState<{ unit: BloodUnit; operation: Operation }>();
  const [replacementUnitId, setReplacementUnitId] = useState<number>();
  const [reservedUnits, setReservedUnits] = useState<BloodUnit[]>([]);
  const [loading, setLoading] = useState(false);
  const [messageApi, contextHolder] = message.useMessage();
  const [donorForm] = Form.useForm();
  const [donationForm] = Form.useForm();
  const [operationForm] = Form.useForm();
  const [operationEditForm] = Form.useForm();
  const [configForm] = Form.useForm();
  const [closeoutForm] = Form.useForm();

  const reload = useCallback(async () => {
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
      setDonors(d);
      setDonations(dn);
      setUnits(u);
      setOperations(o);
      setSurgeryRooms(rooms);
      setConfig(settings);
      configForm.setFieldsValue({ ...settings, simulatedDate: dayjs(settings.simulatedDate) });
    } catch (error) {
      messageApi.error(error instanceof Error ? error.message : 'Could not load blood-bank data');
    } finally {
      setLoading(false);
    }
  }, [configForm, messageApi]);

  useEffect(() => { void reload(); }, [reload]);

  const action = async (work: () => Promise<unknown>, success: string) => {
    try {
      await work();
      messageApi.success(success);
      await reload();
    } catch (error) {
      messageApi.error(error instanceof Error ? error.message : 'Request failed');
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
      scheduledAt: dayjs(operation.scheduledAt),
      surgeryRoomCode: operation.surgeryRoomCode,
      requiredUnits: operation.requiredUnits,
    });
  };

  const requestCompletion = (operation: Operation) => {
    if (config && dayjs(operation.scheduledAt).isAfter(dayjs(config.simulatedDate), 'day')) {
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
    if (!quarantineRequest) return;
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
    }
  };

  const donorColumns: ColumnsType<Donor> = [
    { title: 'Donor code', dataIndex: 'donorCode' },
    { title: 'Fictional name', dataIndex: 'displayName' },
    { title: 'Blood type', dataIndex: 'bloodTypeCode', render: (v: string) => <Tag>{bloodTypeLabel(v)}</Tag> },
    { title: 'Last recorded donation', dataIndex: 'lastDonationDate', render: (v: string | null) => v ?? 'Never' },
    { title: 'Cooldown days remaining', dataIndex: 'cooldownDaysRemaining', render: (days: number) => `${days ?? 0} days` },
  ];
  const donationColumns: ColumnsType<Donation> = [
    { title: 'Date', dataIndex: 'donatedOn' },
    { title: 'Donor', dataIndex: 'donorId', render: (id: number) => donors.find((d) => d.id === id)?.displayName ?? `#${id}` },
    { title: 'Volume (mL)', dataIndex: 'volumeMl' },
    { title: 'Result', dataIndex: 'result', render: (v: string) => <Tag color={v === 'ACCEPTED' ? 'green' : v === 'LOW_VOLUME' ? 'orange' : 'red'}>{v}</Tag> },
    { title: 'Correction', render: (_: unknown, row: Donation) => <Button onClick={() => { setEditingDonation(row); donationForm.setFieldsValue({ donatedOn: dayjs(row.donatedOn), volumeMl: row.volumeMl, result: row.result === 'LOW_VOLUME' ? 'ACCEPTED' : row.result }); }}>Edit</Button> },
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
    { title: 'Handling history', render: (_: unknown, row: BloodUnit) => <Button onClick={() => void showEvents(row)}>View history</Button> },
    { title: 'Actions', render: (_: unknown, row: BloodUnit) => (
      <Space wrap>
        {(row.status === 'AVAILABLE' || row.status === 'RESERVED') && <Button onClick={() => void showQuarantine(row)}>Quarantine</Button>}
        {row.status === 'QUARANTINED' && <Button onClick={() => void action(() => bloodBankApi.markUnitForDiscard(row.id, 'Disposal approved'), 'Unit marked to be discarded')}>Mark for discard</Button>}
        {row.status === 'TO_BE_DISCARDED' && <Button danger onClick={() => void action(() => bloodBankApi.discardUnit(row.id, 'Physical disposal confirmed'), 'Disposal recorded')}>Confirm discard</Button>}
        {(row.status === 'QUARANTINED' || row.status === 'TO_BE_DISCARDED')
          && config && dayjs(row.expiresOn).isAfter(dayjs(config.simulatedDate), 'day')
          && <Button onClick={() => void action(() => bloodBankApi.restoreUnit(row.id, 'Unit cleared after review'), 'Unit restored')}>Restore</Button>}
      </Space>
    ) },
  ];
  const operationColumns: ColumnsType<Operation> = [
    { title: 'Procedure', dataIndex: 'operationCode' },
    { title: 'Surgery room', dataIndex: 'surgeryRoomCode', render: (code: string) => surgeryRooms.find((room) => room.code === code)?.name ?? code },
    { title: 'Scheduled', dataIndex: 'scheduledAt', render: (v: string) => dayjs(v).format('YYYY-MM-DD HH:mm') },
    { title: 'Days from today', dataIndex: 'daysFromToday', render: (days: number) => <Tag color={days === 0 ? 'gold' : days > 0 ? 'blue' : 'default'}>{days > 0 ? `+${days}` : days}</Tag> },
    { title: 'Requested type', dataIndex: 'requestedBloodTypeCode', render: (v: string) => <Tag>{bloodTypeLabel(v)}</Tag> },
    { title: 'Timing', dataIndex: 'scheduleAssessment', render: (v: string) => <Tag color={scheduleColors[v]}>{v}</Tag> },
    { title: 'Units', render: (_: unknown, row: Operation) => showOperationAllocation(row) ? (
      <div
        role="img"
        aria-label={`${row.allocatedUnits ?? 0} of ${row.requiredUnits} required units allocated`}
        title={`${row.allocatedUnits ?? 0} of ${row.requiredUnits} required units allocated`}
        style={{ display: 'flex', gap: 3, alignItems: 'center', minWidth: 48 }}
      >
        {operationUnitSlots(row.requiredUnits, row.allocatedUnits).map((filled, index) => (
          <span key={index} aria-hidden="true" style={{
            display: 'inline-block',
            width: 10,
            height: 12,
            border: `1px solid ${filled ? '#cf1322' : '#8c8c8c'}`,
            borderRadius: 2,
            backgroundColor: filled ? '#cf1322' : 'transparent',
          }} />
        ))}
      </div>
    ) : null },
    { title: 'Status', dataIndex: 'status' },
    { title: 'Allocation', render: (_: unknown, row: Operation) => showOperationAllocation(row) ? (
      <Space>
        <Select
          placeholder="Available compatible unit"
          style={{ width: 220 }}
          options={units.filter((u) => u.status === 'AVAILABLE').map((u) => ({
            value: u.id,
            label: `${u.unitCode} · ${bloodTypeLabel(u.bloodTypeCode)}`,
            disabled: !compatible(row.requestedBloodTypeCode, u.bloodTypeCode),
          }))}
          onChange={(unitId: number) => void action(() => bloodBankApi.allocate(row.id, unitId), 'Unit reserved')}
        />
        <Button onClick={() => void action(() => bloodBankApi.confirmCentral(row.id), 'Central mock confirmed availability')}>Mock X-Road check</Button>
        <>
          <Button onClick={() => editOperation(row)}>Edit</Button>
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
      <Tabs activeKey={activeTab} items={[
        { key: 'units', label: <Link to="/bloodbank/units">Inventory</Link>, children: <Table rowKey="id" loading={loading} dataSource={[...units].sort((a, b) => inventoryOrder(a, config?.simulatedDate) - inventoryOrder(b, config?.simulatedDate) || a.unitCode.localeCompare(b.unitCode))} columns={unitColumns} /> },
        { key: 'operations', label: <Link to="/bloodbank/operations">Operations</Link>, children: <>
          <Form form={operationForm} layout="inline" onFinish={(values) => void action(() => bloodBankApi.createOperation({ ...values, scheduledAt: (values.scheduledAt as Dayjs).toISOString() }), 'Operation scheduled')} style={{ marginBottom: 16 }}>
            <Form.Item name="operationCode" rules={[{ required: true }]}><Input placeholder="Procedure code" /></Form.Item>
            <Form.Item name="surgeryRoomCode" rules={[{ required: true }]}><Select placeholder="Surgery room" style={{ width: 180 }} options={surgeryRooms.map((room) => ({ value: room.code, label: room.name }))} /></Form.Item>
            <Form.Item name="scheduledAt" rules={[{ required: true }]}><DatePicker showTime /></Form.Item>
            <Form.Item name="requestedBloodTypeCode" rules={[{ required: true }]}><Select placeholder="Blood type" style={{ width: 120 }} options={bloodTypes.map((v) => ({ value: v, label: bloodTypeLabel(v) }))} /></Form.Item>
            <Form.Item name="requiredUnits" rules={[{ required: true }]}><InputNumber min={1} max={10} placeholder="Units" /></Form.Item>
            <Button type="primary" htmlType="submit">Schedule operation</Button>
          </Form>
          <Table rowKey="id" loading={loading} dataSource={operations} columns={operationColumns} rowClassName={(row) => row.daysFromToday === 0 ? 'operation-today' : ''} />
        </> },
        { key: 'donations', label: <Link to="/bloodbank/donations">Donations</Link>, children: <>
          <Form form={donationForm} layout="inline" onFinish={(values) => void action(() => bloodBankApi.createDonation({ donorId: values.donorId, donatedOn: (values.donatedOn as Dayjs).format('YYYY-MM-DD'), volumeMl: values.volumeMl, result: values.result }), 'Donation recorded')} style={{ marginBottom: 16 }}>
            <Form.Item name="donorId" rules={[{ required: true }]}><Select placeholder="Fictional donor" style={{ width: 200 }} options={donors.map((d) => ({ value: d.id, label: `${d.displayName} · ${bloodTypeLabel(d.bloodTypeCode)}` }))} onChange={(id: number) => void showRecentDonations(id)} /></Form.Item>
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
                  donationForm.setFieldsValue({ donatedOn: dayjs(record.donatedOn), volumeMl: record.volumeMl, result: record.result === 'LOW_VOLUME' ? 'ACCEPTED' : record.result });
                  setRecentDonations([]);
                }}>Edit this donation</Button>
              </Space>)}
              <Button size="small" onClick={() => setRecentDonations([])}>Continue as a new donation</Button>
            </Space>}
            style={{ marginBottom: 16 }}
          />}
          {config && <Alert type="info" message={`Every recorded donation attempt starts a ${config.cooldownDays}-day cooldown. Collections below ${config.minimumDonationMl} mL are recorded as low volume and discarded.`} style={{ marginBottom: 16 }} />}
          <Table rowKey="id" loading={loading} dataSource={donations} columns={donationColumns} />
        </> },
        { key: 'donors', label: <Link to="/bloodbank/donors">Donors</Link>, children: <>
          <Form form={donorForm} layout="inline" onFinish={(values) => void action(() => bloodBankApi.createDonor(values), 'Fictional donor created')} style={{ marginBottom: 16 }}>
            <Form.Item name="donorCode" rules={[{ required: true }]}><Input placeholder="Donor code" /></Form.Item>
            <Form.Item name="displayName" rules={[{ required: true }]}><Input placeholder="Fictional name" /></Form.Item>
            <Form.Item name="bloodTypeCode" rules={[{ required: true }]}><Select placeholder="Blood type" style={{ width: 140 }} options={bloodTypes.map((v) => ({ value: v, label: bloodTypeLabel(v) }))} /></Form.Item>
            <Button type="primary" htmlType="submit">Add fictional donor</Button>
          </Form>
          <Table rowKey="id" loading={loading} dataSource={donors} columns={donorColumns} />
        </> },
        { key: 'settings', label: <Link to="/bloodbank/settings">Settings & clock</Link>, children: <>
          <Alert type="info" showIcon message="Presenter controls apply immediately and are stored locally in config/bloodbank-local-config.json." style={{ marginBottom: 16 }} />
          {config && <Form form={configForm} layout="vertical" onFinish={(values) => void action(() => bloodBankApi.updateConfiguration({
            shelfLifeDays: values.shelfLifeDays,
            minimumDonationMl: values.minimumDonationMl,
            maximumDonationMl: values.maximumDonationMl,
            cooldownDays: values.cooldownDays,
            recentDonationWarningDays: values.recentDonationWarningDays,
            simulatedDate: (values.simulatedDate as Dayjs).format('YYYY-MM-DD'),
          }), 'Settings saved')} style={{ maxWidth: 480 }}>
            <Form.Item name="shelfLifeDays" label="Shelf life (days)" rules={[{ required: true }]}><InputNumber min={1} max={365} /></Form.Item>
            <Form.Item name="minimumDonationMl" label="Minimum collection (mL)" rules={[{ required: true }]}><InputNumber min={1} max={2000} /></Form.Item>
            <Form.Item name="maximumDonationMl" label="Maximum collection (mL)" rules={[{ required: true }]}><InputNumber min={1} max={2000} /></Form.Item>
            <Form.Item name="cooldownDays" label="Donation-attempt cooldown (days)" rules={[{ required: true }]}><InputNumber min={1} max={365} /></Form.Item>
            <Form.Item name="recentDonationWarningDays" label="Recent donation warning window (days)" rules={[{ required: true }]}><InputNumber min={1} max={365} /></Form.Item>
            <Form.Item name="simulatedDate" label="Simulated current date" rules={[{ required: true }]}><DatePicker /></Form.Item>
            <Button type="primary" htmlType="submit">Save settings</Button>
          </Form>}
          {config && <Space style={{ marginTop: 16 }}>
            <span>Simulated date: {config.simulatedDate}</span>
            <Button onClick={() => void action(() => bloodBankApi.advanceClock(1), 'Clock advanced by one day')}>Advance 1 day</Button>
            <Button onClick={() => void action(() => bloodBankApi.advanceClock(30), 'Clock advanced by 30 days')}>Advance 30 days</Button>
            <Button onClick={() => void action(() => bloodBankApi.resetClock(), 'Clock reset to today')}>Reset to today</Button>
          </Space>}
        </> },
      ]} />
      <Modal title={`Handling history · ${eventUnit ?? ''}`} open={!!eventUnit} onCancel={() => setEventUnit(undefined)} footer={null}>
        <Table<UnitEvent> rowKey="id" dataSource={events} pagination={false} columns={[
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
        okText={replacementUnitId === undefined ? 'Quarantine without replacement' : 'Quarantine and replace'}
      >
        {quarantineRequest && <Space direction="vertical" style={{ width: '100%' }}>
          <Alert
            type="warning"
            showIcon
            message={`This unit was scheduled for a ${bloodTypeLabel(quarantineRequest.operation.requestedBloodTypeCode)} patient on ${dayjs(quarantineRequest.operation.scheduledAt).format('YYYY-MM-DD')}.`}
            description="Choose a compatible available unit to replace it. If you continue without one, the operation will have a unit shortage."
          />
          <Select
            allowClear
            placeholder="Compatible available replacement (optional)"
            style={{ width: '100%' }}
            value={replacementUnitId}
            onChange={(value: number | undefined) => setReplacementUnitId(value)}
            options={units
              .filter((candidate) => candidate.status === 'AVAILABLE'
                && compatible(quarantineRequest.operation.requestedBloodTypeCode, candidate.bloodTypeCode))
              .map((candidate) => ({ value: candidate.id, label: `${candidate.unitCode} · ${bloodTypeLabel(candidate.bloodTypeCode)}` }))}
          />
        </Space>}
      </Modal>
      <Modal title="Edit procedure time slot" open={!!editingOperation} onCancel={() => setEditingOperation(undefined)} onOk={() => operationEditForm.submit()}>
        <Form form={operationEditForm} layout="vertical" onFinish={async (values) => {
          if (!editingOperation) return;
          try {
            await bloodBankApi.updateOperation(editingOperation.id, {
              scheduledAt: (values.scheduledAt as Dayjs).toISOString(),
              surgeryRoomCode: values.surgeryRoomCode,
              requiredUnits: values.requiredUnits,
            });
            messageApi.success('Procedure updated');
            setEditingOperation(undefined);
            await reload();
          } catch (error) {
            messageApi.error(error instanceof Error ? error.message : 'Could not update procedure');
          }
        }}>
          <Form.Item name="scheduledAt" label="Scheduled time" rules={[{ required: true }]}><DatePicker showTime /></Form.Item>
          <Form.Item name="surgeryRoomCode" label="Surgery room" rules={[{ required: true }]}><Select options={surgeryRooms.map((room) => ({ value: room.code, label: room.name }))} /></Form.Item>
          <Form.Item name="requiredUnits" label="Required units" rules={[{ required: true }]}><InputNumber min={editingOperation?.allocatedUnits ?? 1} max={10} /></Form.Item>
          <Alert type="info" message="Procedure code and requested blood type cannot be changed. Required units cannot be less than active reservations." />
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
      <Modal title="Correct donation record" open={!!editingDonation} onCancel={() => setEditingDonation(undefined)} onOk={() => donationForm.submit()}>
        <Form form={donationForm} layout="vertical" onFinish={(values) => {
          if (!editingDonation) return;
          void action(() => bloodBankApi.updateDonation(editingDonation.id, {
            donatedOn: (values.donatedOn as Dayjs).format('YYYY-MM-DD'),
            volumeMl: values.volumeMl,
            result: values.result,
          }), 'Donation corrected').then(() => setEditingDonation(undefined));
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
          padding: '6px 10px',
          background: '#fff',
          border: '1px solid #d9d9d9',
          borderRadius: 4,
          fontSize: 12,
        }}
      >
        Current app date: {config.simulatedDate}
      </footer>}
    </main>
  );
};

function compatible(recipient: string, unit: string): boolean {
  const table: Record<string, string[]> = {
    O_NEG: ['O_NEG'], O_POS: ['O_NEG', 'O_POS'], A_NEG: ['O_NEG', 'A_NEG'],
    A_POS: ['O_NEG', 'O_POS', 'A_NEG', 'A_POS'], B_NEG: ['O_NEG', 'B_NEG'],
    B_POS: ['O_NEG', 'O_POS', 'B_NEG', 'B_POS'], AB_NEG: ['O_NEG', 'A_NEG', 'B_NEG', 'AB_NEG'],
    AB_POS: bloodTypes,
  };
  return table[recipient]?.includes(unit) ?? false;
}

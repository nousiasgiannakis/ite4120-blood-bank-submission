import { useEffect, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { Button, DatePicker, Form, Popconfirm } from 'antd';
import dayjs from 'dayjs';
import { IdcardOutlined } from '@ant-design/icons';
import { useDataController } from '@helex/core';
import { ResourceForm, useAppNotification, type ResourceFormSection } from '@helex/ui';
import { bloodBankApi, type Donor } from '../../api-bloodbank';

const DateField = ({ value, onChange, maximum }: { value?: unknown; onChange?: (v: string | null) => void; maximum: string }) => (
  <DatePicker value={value ? dayjs(String(value)) : null} onChange={(v) => onChange?.(v ? v.format('YYYY-MM-DD') : null)}
    disabledDate={(date) => date.isAfter(dayjs(maximum), 'day')} />
);

export const DonorDetail = () => {
  const { id } = useParams();
  const donorId = Number(id);
  const navigate = useNavigate();
  const notify = useAppNotification();
  const [form] = Form.useForm<Donor>();
  const dc = useDataController<Donor>({} as Donor);
  const [mode, setMode] = useState<'view' | 'edit'>('view');
  const [today, setToday] = useState('');
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [deleting, setDeleting] = useState(false);

  useEffect(() => {
    let cancelled = false;
    Promise.all([bloodBankApi.donor(donorId), bloodBankApi.configuration()]).then(([donor, config]) => {
      if (cancelled) return;
      dc.load(donor);
      form.setFieldsValue(donor);
      setToday(config.simulatedDate);
    }).catch((e: Error) => { if (!cancelled) { notify.error('Could not load donor', e.message); navigate('/bloodbank/donors'); } })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
    // The controller and form are stable for this record route.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [donorId, notify]);

  const save = async (values: Donor) => {
    setSaving(true);
    try {
      const donor = await bloodBankApi.updateDonor(donorId, { displayName: values.displayName, externalLastDonationDate: values.externalLastDonationDate || null });
      dc.load(donor);
      form.setFieldsValue(donor);
      setMode('view');
      notify.success('Donor updated', donor.displayName);
    } catch (e) { notify.error('Save failed', (e as Error).message); }
    finally { setSaving(false); }
  };
  const retire = async () => {
    setDeleting(true);
    try {
      await bloodBankApi.retireDonor(donorId);
      notify.success('Donor retired', 'Donation history is retained.');
      navigate('/bloodbank/donors');
    } catch (e) { notify.error('Retirement failed', (e as Error).message); setDeleting(false); }
  };
  const sections: ResourceFormSection<Donor>[] = [{
    key: 'donor', title: 'Donor details', fields: [
      { name: 'donorCode', label: 'Donor code', type: 'text', modeOverride: 'view' },
      { name: 'bloodTypeCode', label: 'Blood type', type: 'text', modeOverride: 'view' },
      { name: 'displayName', label: 'Fictional name', type: 'text', required: true, rules: [{ required: true, whitespace: true, max: 255 }] },
      { name: 'externalLastDonationDate', label: 'External last donation', type: 'custom', render: ({ value, onChange }) => <DateField value={value} onChange={onChange} maximum={today} />, viewRender: (value) => value ? String(value) : 'Not set' },
      { name: 'lastDonationDate', label: 'Latest recorded donation', type: 'text', modeOverride: 'view' },
      { name: 'cooldownDaysRemaining', label: 'Cooldown days remaining', type: 'text', modeOverride: 'view' },
    ],
  }];
  return <ResourceForm<Donor> mode={mode} entityLabel="Donor" icon={<IdcardOutlined />} name={dc.current.displayName} subtitle={dc.current.donorCode}
    loading={loading} saving={saving} deleting={deleting} form={form} dataController={dc} initialValues={dc.current} sections={sections}
    headerActions={mode === 'view' ? <Popconfirm title="Retire this donor?" description="History is retained; new donations are blocked until reactivation." okText="Retire" cancelText="Cancel" onConfirm={retire}><Button danger disabled={loading || deleting}>Retire</Button></Popconfirm> : undefined}
    onBack={() => navigate('/bloodbank/donors')} onEdit={() => setMode('edit')}
    onCancel={() => { dc.reset(); form.setFieldsValue(dc.original ?? dc.current); setMode('view'); }} onSave={save}
    onDelete={retire} deleteLabel="Retire" deleteConfirmText="Retire this donor? Their donations and history remain, but new donations are blocked until reactivation." />;
};

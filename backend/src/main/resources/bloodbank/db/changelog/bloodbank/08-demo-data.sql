--liquibase formatted sql

--changeset ite4120:bloodbank-demo-data context:demo
--comment Fictional local demonstration records
insert into bloodbank.donor (donor_code, display_name, blood_type_code)
select v.donor_code, v.display_name, v.blood_type_code
  from (values
	  ('DEMO-D-001', 'Alex Sample', 'O_NEG'),
	  ('DEMO-D-002', 'Jamie Example', 'A_POS'),
	  ('DEMO-D-003', 'Taylor Fiction', 'B_POS'),
	  ('DEMO-D-004', 'Morgan Demo', 'AB_POS')
  ) as v(donor_code, display_name, blood_type_code)
 where not exists (select 1 from bloodbank.donor d where d.donor_code = v.donor_code and d.sys_status = 'A');

insert into bloodbank.donation (donor_id, donated_on, volume_ml, result)
select d.id, current_date - interval '3 days', 450, 'ACCEPTED'
  from bloodbank.donor d
 where d.donor_code = 'DEMO-D-001'
   and not exists (select 1 from bloodbank.donation x where x.donor_id = d.id and x.donated_on = current_date - interval '3 days');
insert into bloodbank.donation (donor_id, donated_on, volume_ml, result)
select d.id, current_date - interval '5 days', 470, 'ACCEPTED'
  from bloodbank.donor d
 where d.donor_code = 'DEMO-D-002'
   and not exists (select 1 from bloodbank.donation x where x.donor_id = d.id and x.donated_on = current_date - interval '5 days');
insert into bloodbank.donation (donor_id, donated_on, volume_ml, result)
select d.id, current_date - interval '8 days', 430, 'ACCEPTED'
  from bloodbank.donor d
 where d.donor_code = 'DEMO-D-003'
   and not exists (select 1 from bloodbank.donation x where x.donor_id = d.id and x.donated_on = current_date - interval '8 days');
insert into bloodbank.donation (donor_id, donated_on, volume_ml, result)
select d.id, current_date - interval '10 days', 450, 'REJECTED'
  from bloodbank.donor d
 where d.donor_code = 'DEMO-D-004'
   and not exists (select 1 from bloodbank.donation x where x.donor_id = d.id and x.donated_on = current_date - interval '10 days');

insert into bloodbank.blood_unit (unit_code, donation_id, blood_type_code, status, expires_on)
select v.unit_code, d.id, donor.blood_type_code, v.status, d.donated_on + 42
  from (values
	  ('DEMO-BU-001', 'DEMO-D-001', 'RESERVED'),
	  ('DEMO-BU-002', 'DEMO-D-002', 'AVAILABLE'),
	  ('DEMO-BU-003', 'DEMO-D-003', 'AVAILABLE')
  ) as v(unit_code, donor_code, status)
  join bloodbank.donor donor on donor.donor_code = v.donor_code
  join bloodbank.donation d on d.donor_id = donor.id and d.result = 'ACCEPTED'
 where not exists (select 1 from bloodbank.blood_unit u where u.unit_code = v.unit_code and u.sys_status = 'A');

insert into bloodbank.operation (operation_code, hospital_name, scheduled_at, requested_blood_type_code, required_units, status)
select v.operation_code, v.hospital_name, current_timestamp + interval '2 days', v.blood_type, v.required_units, 'PLANNED'
  from (values
	  ('DEMO-OP-001', 'Northside Teaching Hospital', 'O_NEG', 2),
	  ('DEMO-OP-002', 'Riverside Teaching Hospital', 'A_POS', 1)
  ) as v(operation_code, hospital_name, blood_type, required_units)
 where not exists (select 1 from bloodbank.operation o where o.operation_code = v.operation_code and o.sys_status = 'A');

insert into bloodbank.unit_allocation (unit_id, operation_id, allocated_at, state)
select u.id, o.id, current_timestamp, 'ACTIVE'
  from bloodbank.blood_unit u
  join bloodbank.operation o on o.operation_code = 'DEMO-OP-001'
 where u.unit_code = 'DEMO-BU-001'
   and not exists (select 1 from bloodbank.unit_allocation a where a.unit_id = u.id and a.state = 'ACTIVE');

insert into bloodbank.unit_event (unit_id, event_type, occurred_at, operation_id, note)
select u.id, v.event_type, current_timestamp - v.days_ago * interval '1 day', null, v.note
  from (values
	  ('DEMO-BU-001', 'DONATED', 3, 'Fictional donation recorded'),
	  ('DEMO-BU-001', 'AVAILABLE', 3, 'Unit released to inventory'),
	  ('DEMO-BU-002', 'DONATED', 5, 'Fictional donation recorded'),
	  ('DEMO-BU-002', 'AVAILABLE', 5, 'Unit released to inventory'),
	  ('DEMO-BU-003', 'DONATED', 8, 'Fictional donation recorded'),
	  ('DEMO-BU-003', 'AVAILABLE', 8, 'Unit released to inventory')
  ) as v(unit_code, event_type, days_ago, note)
  join bloodbank.blood_unit u on u.unit_code = v.unit_code
 where not exists (select 1 from bloodbank.unit_event e where e.unit_id = u.id and e.event_type = v.event_type and e.operation_id is null);

insert into bloodbank.unit_event (unit_id, event_type, occurred_at, operation_id, note)
select u.id, 'RESERVED', current_timestamp, o.id, 'Reserved for fictional operation DEMO-OP-001'
  from bloodbank.blood_unit u
  join bloodbank.operation o on o.operation_code = 'DEMO-OP-001'
 where u.unit_code = 'DEMO-BU-001'
   and not exists (select 1 from bloodbank.unit_event e where e.unit_id = u.id and e.event_type = 'RESERVED' and e.operation_id = o.id);
--

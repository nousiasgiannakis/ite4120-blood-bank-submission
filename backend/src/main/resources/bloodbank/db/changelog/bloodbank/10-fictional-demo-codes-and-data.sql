--liquibase formatted sql

--changeset ite4120:bloodbank-10-fictional-demo-codes-and-data context:demo
--comment Remove demo prefixes and add fictional presentation records
update bloodbank.donor
   set donor_code = replace(donor_code, 'DEMO-', '')
 where donor_code like 'DEMO-%' and sys_status = 'A';

update bloodbank.blood_unit
   set unit_code = replace(unit_code, 'DEMO-', '')
 where unit_code like 'DEMO-%' and sys_status = 'A';

update bloodbank.operation
   set operation_code = replace(operation_code, 'DEMO-', '')
 where operation_code like 'DEMO-%' and sys_status = 'A';

insert into bloodbank.donor (donor_code, display_name, blood_type_code)
select v.donor_code, v.display_name, v.blood_type_code
  from (values
	  ('D-005', 'Quinn Fiction', 'O_POS'),
	  ('D-006', 'Casey Sample', 'A_NEG'),
	  ('D-007', 'Riley Example', 'B_NEG'),
	  ('D-008', 'Drew Fiction', 'AB_NEG')
  ) as v(donor_code, display_name, blood_type_code)
 where not exists (select 1 from bloodbank.donor d where d.donor_code = v.donor_code and d.sys_status = 'A');

insert into bloodbank.donation (donor_id, donated_on, volume_ml, result)
select d.id, current_date - v.days_ago, v.volume_ml, 'ACCEPTED'
  from (values
	  ('D-005', 1, 460),
	  ('D-006', 2, 440),
	  ('D-007', 4, 500),
	  ('D-008', 6, 420)
  ) as v(donor_code, days_ago, volume_ml)
  join bloodbank.donor d on d.donor_code = v.donor_code and d.sys_status = 'A'
 where not exists (select 1 from bloodbank.donation x where x.donor_id = d.id and x.donated_on = current_date - v.days_ago);

insert into bloodbank.blood_unit (unit_code, donation_id, blood_type_code, status, expires_on)
select 'BU-' || d.id, d.id, donor.blood_type_code, 'AVAILABLE', d.donated_on + 42
  from bloodbank.donation d
  join bloodbank.donor donor on donor.id = d.donor_id
 where donor.donor_code in ('D-005', 'D-006', 'D-007', 'D-008')
   and d.result = 'ACCEPTED'
   and not exists (select 1 from bloodbank.blood_unit u where u.donation_id = d.id and u.sys_status = 'A');

insert into bloodbank.unit_event (unit_id, event_type, occurred_at, note)
select u.id, ev.event_type, current_timestamp - v.days_ago * interval '1 day', v.note
  from (values
	  ('D-005', 1, 'Donation recorded'),
	  ('D-006', 2, 'Donation recorded'),
	  ('D-007', 4, 'Donation recorded'),
	  ('D-008', 6, 'Donation recorded')
  ) as v(donor_code, days_ago, note)
  join bloodbank.donor d on d.donor_code = v.donor_code and d.sys_status = 'A'
  join bloodbank.blood_unit u on u.donation_id = (
	  select max(dn.id) from bloodbank.donation dn where dn.donor_id = d.id and dn.result = 'ACCEPTED'
  ) and u.sys_status = 'A'
  cross join (values ('DONATED'), ('AVAILABLE')) as ev(event_type)
 where not exists (select 1 from bloodbank.unit_event e where e.unit_id = u.id and e.event_type = ev.event_type and e.sys_status = 'A');

insert into bloodbank.operation (operation_code, hospital_name, scheduled_at, requested_blood_type_code, required_units, status)
select v.operation_code, v.hospital_name, current_timestamp + v.days_ahead * interval '1 day', v.blood_type, v.required_units, 'PLANNED'
  from (values
	  ('OP-003', 'Fictional City Hospital', 3, 'B_POS', 2),
	  ('OP-004', 'Example Regional Hospital', 5, 'AB_NEG', 1)
  ) as v(operation_code, hospital_name, days_ahead, blood_type, required_units)
 where not exists (select 1 from bloodbank.operation o where o.operation_code = v.operation_code and o.sys_status = 'A');
--

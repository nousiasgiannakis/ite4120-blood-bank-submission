--liquibase formatted sql

--changeset ite4120:bloodbank-11-presentation-data context:demo
--comment Replace the original fictional seed records with lifecycle-focused presentation data
delete from bloodbank.unit_event e
 where e.unit_id in (
	 select u.id
	   from bloodbank.blood_unit u
	   join bloodbank.donation dn on dn.id = u.donation_id
	   join bloodbank.donor d on d.id = dn.donor_id
	  where d.donor_code in ('D-001', 'D-002', 'D-003', 'D-004', 'D-005', 'D-006', 'D-007', 'D-008')
 )
	or e.operation_id in (
	 select id from bloodbank.operation where operation_code in ('OP-001', 'OP-002', 'OP-003', 'OP-004')
 );

delete from bloodbank.unit_allocation a
 where a.unit_id in (
	 select u.id
	   from bloodbank.blood_unit u
	   join bloodbank.donation dn on dn.id = u.donation_id
	   join bloodbank.donor d on d.id = dn.donor_id
	  where d.donor_code in ('D-001', 'D-002', 'D-003', 'D-004', 'D-005', 'D-006', 'D-007', 'D-008')
 )
	or a.operation_id in (
	 select id from bloodbank.operation where operation_code in ('OP-001', 'OP-002', 'OP-003', 'OP-004')
 );

delete from bloodbank.blood_unit u
 using bloodbank.donation dn, bloodbank.donor d
 where u.donation_id = dn.id
   and dn.donor_id = d.id
   and d.donor_code in ('D-001', 'D-002', 'D-003', 'D-004', 'D-005', 'D-006', 'D-007', 'D-008');

delete from bloodbank.donation dn
 using bloodbank.donor d
 where dn.donor_id = d.id
   and d.donor_code in ('D-001', 'D-002', 'D-003', 'D-004', 'D-005', 'D-006', 'D-007', 'D-008');

delete from bloodbank.donor
 where donor_code in ('D-001', 'D-002', 'D-003', 'D-004', 'D-005', 'D-006', 'D-007', 'D-008');

delete from bloodbank.operation
 where operation_code in ('OP-001', 'OP-002', 'OP-003', 'OP-004');

insert into bloodbank.donor (donor_code, display_name, blood_type_code)
select v.donor_code, v.display_name, v.blood_type_code
  from (values
	  ('D-101', 'Mari Tamm', 'O_NEG'),
	  ('D-102', 'Kaur Saar', 'A_POS'),
	  ('D-103', 'Liis Kask', 'B_POS'),
	  ('D-104', 'Rasmus Oja', 'AB_POS'),
	  ('D-105', 'Anu Parn', 'A_NEG'),
	  ('D-106', 'Marek Lepp', 'O_POS'),
	  ('D-107', 'Eleri Kivi', 'B_NEG'),
	  ('D-108', 'Sander Teder', 'AB_NEG'),
	  ('D-109', 'Nora Veski', 'A_POS'),
	  ('D-110', 'Robin Pold', 'O_POS'),
	  ('D-111', 'Grete Ilves', 'B_POS'),
	  ('D-112', 'Joonas Hall', 'O_NEG')
  ) as v(donor_code, display_name, blood_type_code);

insert into bloodbank.donation (donor_id, donated_on, volume_ml, result)
select d.id, current_date - v.days_ago, v.volume_ml, v.result
  from (values
	  ('D-101', 3, 450, 'ACCEPTED'),
	  ('D-102', 5, 470, 'ACCEPTED'),
	  ('D-103', 7, 430, 'ACCEPTED'),
	  ('D-104', 10, 500, 'ACCEPTED'),
	  ('D-105', 1, 450, 'REJECTED'),
	  ('D-106', 4, 350, 'LOW_VOLUME'),
	  ('D-107', 20, 460, 'ACCEPTED'),
	  ('D-108', 15, 440, 'ACCEPTED'),
	  ('D-109', 4, 480, 'ACCEPTED'),
	  ('D-110', 60, 420, 'ACCEPTED'),
	  ('D-111', 20, 450, 'ACCEPTED'),
	  ('D-112', 18, 470, 'ACCEPTED')
  ) as v(donor_code, days_ago, volume_ml, result)
  join bloodbank.donor d on d.donor_code = v.donor_code;

insert into bloodbank.blood_unit (unit_code, donation_id, blood_type_code, status, expires_on)
select v.unit_code, dn.id, d.blood_type_code, v.status, dn.donated_on + 42
  from (values
	  ('D-101', 'BU-101', 'AVAILABLE'),
	  ('D-102', 'BU-102', 'RESERVED'),
	  ('D-103', 'BU-103', 'AVAILABLE'),
	  ('D-104', 'BU-104', 'AVAILABLE'),
	  ('D-106', 'BU-106', 'DISCARDED'),
	  ('D-107', 'BU-107', 'QUARANTINED'),
	  ('D-108', 'BU-108', 'TO_BE_DISCARDED'),
	  ('D-109', 'BU-109', 'AVAILABLE'),
	  ('D-110', 'BU-110', 'EXPIRED'),
	  ('D-111', 'BU-111', 'TRANSFUSED'),
	  ('D-112', 'BU-112', 'AVAILABLE')
  ) as v(donor_code, unit_code, status)
  join bloodbank.donor d on d.donor_code = v.donor_code
  join bloodbank.donation dn on dn.donor_id = d.id;

insert into bloodbank.operation (operation_code, hospital_name, scheduled_at, requested_blood_type_code, required_units, status)
select v.operation_code, v.hospital_name, current_timestamp + v.days_from_now * interval '1 day',
	   v.blood_type_code, v.required_units, v.status
  from (values
	  ('OP-101', 'North Harbour Hospital', 3, 'AB_POS', 2, 'PLANNED'),
	  ('OP-102', 'Riverside Medical Centre', -2, 'B_POS', 2, 'COMPLETED'),
	  ('OP-103', 'Central City Hospital', 7, 'O_NEG', 2, 'PLANNED'),
	  ('OP-104', 'Westside Clinic', 10, 'A_POS', 1, 'PLANNED')
  ) as v(operation_code, hospital_name, days_from_now, blood_type_code, required_units, status);

insert into bloodbank.unit_allocation (unit_id, operation_id, allocated_at, state)
select u.id, o.id, current_timestamp - v.days_ago * interval '1 day', v.state
  from (values
	  ('BU-102', 'OP-101', 0, 'ACTIVE'),
	  ('BU-111', 'OP-102', 2, 'USED'),
	  ('BU-112', 'OP-102', 2, 'CANCELLED')
  ) as v(unit_code, operation_code, days_ago, state)
  join bloodbank.blood_unit u on u.unit_code = v.unit_code
  join bloodbank.operation o on o.operation_code = v.operation_code;

insert into bloodbank.unit_event (unit_id, event_type, occurred_at, operation_id, note)
select u.id, v.event_type, current_timestamp - v.days_ago * interval '1 day', o.id, v.note
  from (values
	  ('BU-101', 'DONATED', 3, null, 'Fictional donation recorded'),
	  ('BU-101', 'AVAILABLE', 3, null, 'Released to inventory'),
	  ('BU-102', 'DONATED', 5, null, 'Fictional donation recorded'),
	  ('BU-102', 'AVAILABLE', 5, null, 'Released to inventory'),
	  ('BU-102', 'RESERVED', 0, 'OP-101', 'Reserved for the scheduled AB-positive operation'),
	  ('BU-103', 'DONATED', 7, null, 'Fictional donation recorded'),
	  ('BU-103', 'AVAILABLE', 7, null, 'Released to inventory'),
	  ('BU-104', 'DONATED', 10, null, 'Fictional donation recorded'),
	  ('BU-104', 'AVAILABLE', 10, null, 'Released to inventory'),
	  ('BU-106', 'DONATED', 4, null, 'Below-minimum fictional collection recorded'),
	  ('BU-106', 'LOW_VOLUME', 4, null, 'Collection below the configured minimum'),
	  ('BU-106', 'DISCARDED', 4, null, 'Low-volume unit is not allocatable'),
	  ('BU-106', 'COOLDOWN_STARTED', 4, null, 'Donor cooldown started after the attempt'),
	  ('BU-107', 'DONATED', 20, null, 'Fictional donation recorded'),
	  ('BU-107', 'AVAILABLE', 20, null, 'Released to inventory'),
	  ('BU-107', 'QUARANTINED', 18, null, 'Condition review in progress'),
	  ('BU-108', 'DONATED', 15, null, 'Fictional donation recorded'),
	  ('BU-108', 'AVAILABLE', 15, null, 'Released to inventory'),
	  ('BU-108', 'QUARANTINED', 14, null, 'Condition review completed'),
	  ('BU-108', 'TO_BE_DISCARDED', 13, null, 'Disposal approved; confirmation pending'),
	  ('BU-109', 'DONATED', 4, null, 'Fictional donation recorded'),
	  ('BU-109', 'AVAILABLE', 4, null, 'Released to inventory; compatible replacement for OP-101'),
	  ('BU-110', 'DONATED', 60, null, 'Fictional donation recorded'),
	  ('BU-110', 'EXPIRED', 18, null, 'Unit expired on its shelf-life date'),
	  ('BU-111', 'DONATED', 20, null, 'Fictional donation recorded'),
	  ('BU-111', 'AVAILABLE', 20, null, 'Released to inventory'),
	  ('BU-111', 'RESERVED', 2, 'OP-102', 'Reserved for completed operation OP-102'),
	  ('BU-111', 'TRANSFUSED', 2, 'OP-102', 'Transfused during completed operation OP-102'),
	  ('BU-112', 'DONATED', 18, null, 'Fictional donation recorded'),
	  ('BU-112', 'AVAILABLE', 18, null, 'Released to inventory'),
	  ('BU-112', 'RESERVED', 2, 'OP-102', 'Reserved for completed operation OP-102'),
	  ('BU-112', 'RETURNED', 2, 'OP-102', 'Unused unit returned to available inventory')
  ) as v(unit_code, event_type, days_ago, operation_code, note)
  join bloodbank.blood_unit u on u.unit_code = v.unit_code
  left join bloodbank.operation o on o.operation_code = v.operation_code;
--

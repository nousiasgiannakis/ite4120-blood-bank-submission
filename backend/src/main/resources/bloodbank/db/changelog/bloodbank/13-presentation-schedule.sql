--liquibase formatted sql

--changeset ite4120:bloodbank-13-presentation-schedule context:demo
--comment Arrange the fictional operations showcase around the simulated current date
delete from bloodbank.unit_event e
  where e.unit_id in (
        select u.id from bloodbank.blood_unit u
        join bloodbank.donation dn on dn.id = u.donation_id
        join bloodbank.donor d on d.id = dn.donor_id
        where d.donor_code in ('DEMO-D-001', 'DEMO-D-002', 'DEMO-D-003')
  ) or e.operation_id in (select id from bloodbank.operation where operation_code in ('DEMO-OP-001', 'DEMO-OP-002'));
 delete from bloodbank.unit_allocation a
  where a.unit_id in (
        select u.id from bloodbank.blood_unit u
        join bloodbank.donation dn on dn.id = u.donation_id
        join bloodbank.donor d on d.id = dn.donor_id
        where d.donor_code in ('DEMO-D-001', 'DEMO-D-002', 'DEMO-D-003')
  ) or a.operation_id in (select id from bloodbank.operation where operation_code in ('DEMO-OP-001', 'DEMO-OP-002'));
 delete from bloodbank.operation where operation_code in ('DEMO-OP-001', 'DEMO-OP-002');
 delete from bloodbank.blood_unit u
  using bloodbank.donation dn, bloodbank.donor d
  where u.donation_id = dn.id and dn.donor_id = d.id
    and d.donor_code in ('DEMO-D-001', 'DEMO-D-002', 'DEMO-D-003');
 delete from bloodbank.donation dn
  using bloodbank.donor d
  where dn.donor_id = d.id and d.donor_code in ('DEMO-D-001', 'DEMO-D-002', 'DEMO-D-003');
 delete from bloodbank.donor where donor_code in ('DEMO-D-001', 'DEMO-D-002', 'DEMO-D-003');

update bloodbank.operation
   set scheduled_at = current_date + interval '5 days' + interval '10 hours',
	   original_scheduled_at = current_date + interval '5 days' + interval '10 hours'
 where operation_code in ('OP-101', 'OP-103');
update bloodbank.operation
   set scheduled_at = current_date + interval '2 days' + interval '10 hours',
	   original_scheduled_at = current_date + interval '2 days' + interval '10 hours'
 where operation_code = 'OP-104';

insert into bloodbank.operation (operation_code, surgery_room_code, scheduled_at, original_scheduled_at,
		requested_blood_type_code, required_units, status, completed_at)
select v.operation_code, v.surgery_room_code,
	   (current_date + v.days_from_today) + time '10:00',
	   (current_date + v.days_from_today) + time '10:00',
	   v.blood_type_code, v.required_units, v.status,
	   case when v.completed_days_offset is null then null
			else (current_date + v.completed_days_offset) + time '10:00' end
  from (values
	  ('OP-105', 'ROOM-02', 2, 'A_POS', 1, 'PLANNED', null::int),
	  ('OP-106', 'ROOM-03', 1, 'B_POS', 2, 'PLANNED', null::int),
	  ('OP-107', 'ROOM-04', 0, 'O_POS', 1, 'PLANNED', null::int),
	  ('OP-108', 'ROOM-01', 0, 'AB_POS', 1, 'PLANNED', null::int),
	  ('OP-109', 'ROOM-02', 0, 'A_NEG', 1, 'PLANNED', null::int),
	  ('OP-110', 'ROOM-03', -1, 'B_NEG', 1, 'PLANNED', null::int),
	  ('OP-111', 'ROOM-04', -2, 'O_NEG', 1, 'PLANNED', null::int),
	  ('OP-112', 'ROOM-01', -2, 'A_POS', 1, 'PLANNED', null::int),
	  ('OP-113', 'ROOM-02', -2, 'B_POS', 1, 'PLANNED', null::int),
	  ('OP-114', 'ROOM-03', -5, 'AB_POS', 1, 'COMPLETED', -6),
	  ('OP-115', 'ROOM-04', -5, 'O_POS', 1, 'CANCELLED', null::int)
  ) as v(operation_code, surgery_room_code, days_from_today, blood_type_code, required_units, status, completed_days_offset);

--

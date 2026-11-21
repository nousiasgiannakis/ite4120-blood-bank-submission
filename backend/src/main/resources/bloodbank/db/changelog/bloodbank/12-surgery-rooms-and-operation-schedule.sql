--liquibase formatted sql

--changeset ite4120:bloodbank-12-surgery-rooms-and-operation-schedule
--comment Replace hospital labels with selectable surgery rooms and track schedule outcomes
create table bloodbank.surgery_room (
	code                    text not null,
	name                    text not null,
	sys_status              char(1),
	sys_version             int,
	sys_created_at          timestamptz,
	sys_created_by          text,
	sys_modified_at         timestamptz,
	sys_modified_by         text,
	constraint surgery_room_pk primary key (code)
);

select core.create_table_metadata('bloodbank.surgery_room');

insert into bloodbank.surgery_room (code, name)
values ('ROOM-01', 'Surgery Room 1'),
	   ('ROOM-02', 'Surgery Room 2'),
	   ('ROOM-03', 'Surgery Room 3'),
	   ('ROOM-04', 'Surgery Room 4');

alter table bloodbank.operation add column surgery_room_code text;
alter table bloodbank.operation add column original_scheduled_at timestamptz;
alter table bloodbank.operation add column completed_at timestamptz;

update bloodbank.operation
   set surgery_room_code = case hospital_name
	   when 'North Harbour Hospital' then 'ROOM-01'
	   when 'Riverside Medical Centre' then 'ROOM-02'
	   when 'Central City Hospital' then 'ROOM-03'
	   when 'Westside Clinic' then 'ROOM-04'
	   else 'ROOM-01'
   end,
	   original_scheduled_at = scheduled_at,
	   completed_at = case when status = 'COMPLETED' then scheduled_at else null end;

alter table bloodbank.operation alter column surgery_room_code set not null;
alter table bloodbank.operation alter column original_scheduled_at set not null;
alter table bloodbank.operation add constraint operation_surgery_room_fk
	foreign key (surgery_room_code) references bloodbank.surgery_room (code);
alter table bloodbank.operation drop column hospital_name;

update bloodbank.blood_unit set status = 'TO_BE_DISCARDED' where status = 'EXPIRED';
insert into bloodbank.unit_event (unit_id, event_type, occurred_at, note)
select u.id, 'EXPIRED', current_timestamp, 'Unit expired on ' || u.expires_on
  from bloodbank.blood_unit u
 where u.status = 'TO_BE_DISCARDED'
   and u.expires_on <= current_date
   and not exists (select 1 from bloodbank.unit_event e where e.unit_id = u.id and e.event_type = 'EXPIRED');

alter table bloodbank.blood_unit drop constraint blood_unit_status_chk;
alter table bloodbank.blood_unit add constraint blood_unit_status_chk
	check (status in ('AVAILABLE', 'RESERVED', 'TRANSFUSED', 'QUARANTINED', 'TO_BE_DISCARDED', 'DISCARDED'));

--
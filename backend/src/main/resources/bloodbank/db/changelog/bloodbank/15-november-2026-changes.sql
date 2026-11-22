--liquibase formatted sql

--changeset ite4120:bloodbank-15-november-2026-changes
--comment Add audited donation voiding and donor external donation dates
alter table bloodbank.donor
	add column external_last_donation_date date;

create table bloodbank.donation_event (
	id                  bigint default nextval('core.seq_id') not null,
	donation_id         bigint not null,
	event_type          text not null,
	occurred_at         timestamptz not null,
	note                text not null,
	sys_status          char(1),
	sys_version         int,
	sys_created_at      timestamptz,
	sys_created_by      text,
	sys_modified_at     timestamptz,
	sys_modified_by     text,
	constraint donation_event_pk primary key (id),
	constraint donation_event_donation_fk foreign key (donation_id) references bloodbank.donation (id),
	constraint donation_event_type_chk check (event_type in ('VOIDED'))
);

select core.create_table_metadata('bloodbank.donation_event');
create unique index donation_event_voided_ukey on bloodbank.donation_event (donation_id)
	where (event_type = 'VOIDED' and sys_status = 'A');
create index donation_event_donation_idx on bloodbank.donation_event (donation_id, occurred_at)
	where (sys_status = 'A');

alter table bloodbank.unit_event drop constraint unit_event_type_chk;
alter table bloodbank.unit_event
	add constraint unit_event_type_chk
	check (event_type in (
		'DONATED', 'AVAILABLE', 'RESERVED', 'TRANSFUSED', 'EXPIRED', 'DISCARDED',
		'QUARANTINED', 'TO_BE_DISCARDED', 'RESTORED', 'RETURNED', 'LOW_VOLUME',
		'COOLDOWN_STARTED', 'DISCARD_CONFIRMED', 'DONATION_CORRECTED'));
--

--liquibase formatted sql

--changeset ite4120:bloodbank-07-unit-event
--comment Append-only handling events
create table bloodbank.unit_event (
	id                  bigint default nextval('core.seq_id') not null,
	unit_id             bigint not null,
	event_type          text not null,
	occurred_at         timestamptz not null,
	operation_id        bigint,
	note                text,
	sys_status          char(1),
	sys_version         int,
	sys_created_at      timestamptz,
	sys_created_by      text,
	sys_modified_at     timestamptz,
	sys_modified_by     text,
	constraint unit_event_pk primary key (id),
	constraint unit_event_unit_fk foreign key (unit_id) references bloodbank.blood_unit (id),
	constraint unit_event_operation_fk foreign key (operation_id) references bloodbank.operation (id),
	constraint unit_event_type_chk check (event_type in ('DONATED', 'AVAILABLE', 'RESERVED', 'TRANSFUSED', 'EXPIRED', 'DISCARDED'))
);

select core.create_table_metadata('bloodbank.unit_event');
create index unit_event_unit_idx on bloodbank.unit_event (unit_id, occurred_at) where (sys_status = 'A');
--

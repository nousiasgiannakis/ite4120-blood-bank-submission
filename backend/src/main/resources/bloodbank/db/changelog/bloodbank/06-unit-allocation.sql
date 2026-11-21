--liquibase formatted sql

--changeset ite4120:bloodbank-06-unit-allocation
--comment Unit-to-operation allocations
create table bloodbank.unit_allocation (
	id                  bigint default nextval('core.seq_id') not null,
	unit_id             bigint not null,
	operation_id        bigint not null,
	allocated_at        timestamptz not null,
	state               text not null,
	sys_status          char(1),
	sys_version         int,
	sys_created_at      timestamptz,
	sys_created_by      text,
	sys_modified_at     timestamptz,
	sys_modified_by     text,
	constraint unit_allocation_pk primary key (id),
	constraint unit_allocation_unit_fk foreign key (unit_id) references bloodbank.blood_unit (id),
	constraint unit_allocation_operation_fk foreign key (operation_id) references bloodbank.operation (id),
	constraint unit_allocation_state_chk check (state in ('ACTIVE', 'CANCELLED', 'USED'))
);

select core.create_table_metadata('bloodbank.unit_allocation');
create unique index unit_allocation_active_ukey on bloodbank.unit_allocation (unit_id) where (state = 'ACTIVE');
--

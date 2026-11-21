--liquibase formatted sql

--changeset ite4120:bloodbank-05-operation
--comment Operations requiring blood
create table bloodbank.operation (
	id                  bigint default nextval('core.seq_id') not null,
	operation_code      text not null,
	hospital_name       text not null,
	scheduled_at        timestamptz not null,
	requested_blood_type_code text not null,
	required_units      int not null,
	status              text not null,
	sys_status          char(1),
	sys_version         int,
	sys_created_at      timestamptz,
	sys_created_by      text,
	sys_modified_at     timestamptz,
	sys_modified_by     text,
	constraint operation_pk primary key (id),
	constraint operation_blood_type_fk foreign key (requested_blood_type_code) references bloodbank.blood_type (code),
	constraint operation_required_units_chk check (required_units between 1 and 10),
	constraint operation_status_chk check (status in ('PLANNED', 'COMPLETED', 'CANCELLED'))
);

select core.create_table_metadata('bloodbank.operation');
create unique index operation_code_ukey on bloodbank.operation (operation_code) where (sys_status = 'A');
--

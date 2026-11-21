--liquibase formatted sql

--changeset ite4120:bloodbank-04-blood-unit
--comment Physical blood unit register
create table bloodbank.blood_unit (
	id                  bigint default nextval('core.seq_id') not null,
	unit_code           text not null,
	donation_id         bigint not null,
	blood_type_code     text not null,
	status              text not null,
	expires_on          date not null,
	sys_status          char(1),
	sys_version         int,
	sys_created_at      timestamptz,
	sys_created_by      text,
	sys_modified_at     timestamptz,
	sys_modified_by     text,
	constraint blood_unit_pk primary key (id),
	constraint blood_unit_donation_fk foreign key (donation_id) references bloodbank.donation (id),
	constraint blood_unit_blood_type_fk foreign key (blood_type_code) references bloodbank.blood_type (code),
	constraint blood_unit_status_chk check (status in ('AVAILABLE', 'RESERVED', 'TRANSFUSED', 'EXPIRED', 'DISCARDED'))
);

select core.create_table_metadata('bloodbank.blood_unit');
create unique index blood_unit_code_ukey on bloodbank.blood_unit (unit_code) where (sys_status = 'A');
create index blood_unit_status_idx on bloodbank.blood_unit (status) where (sys_status = 'A');
--

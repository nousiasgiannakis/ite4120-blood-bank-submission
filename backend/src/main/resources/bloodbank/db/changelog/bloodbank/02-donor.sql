--liquibase formatted sql

--changeset ite4120:bloodbank-02-donor
--comment Fictional donor register
create table bloodbank.donor (
	id                  bigint default nextval('core.seq_id') not null,
	donor_code          text not null,
	display_name        text not null,
	blood_type_code     text not null,
	sys_status          char(1),
	sys_version         int,
	sys_created_at      timestamptz,
	sys_created_by      text,
	sys_modified_at     timestamptz,
	sys_modified_by     text,
	constraint donor_pk primary key (id),
	constraint donor_blood_type_fk foreign key (blood_type_code) references bloodbank.blood_type (code)
);

select core.create_table_metadata('bloodbank.donor');
create unique index donor_code_ukey on bloodbank.donor (donor_code) where (sys_status = 'A');
--

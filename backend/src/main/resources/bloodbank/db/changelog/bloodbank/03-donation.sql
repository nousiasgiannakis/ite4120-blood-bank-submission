--liquibase formatted sql

--changeset ite4120:bloodbank-03-donation
--comment Donation records
create table bloodbank.donation (
	id                  bigint default nextval('core.seq_id') not null,
	donor_id            bigint not null,
	donated_on          date not null,
	volume_ml           int not null,
	result              text not null,
	sys_status          char(1),
	sys_version         int,
	sys_created_at      timestamptz,
	sys_created_by      text,
	sys_modified_at     timestamptz,
	sys_modified_by     text,
	constraint donation_pk primary key (id),
	constraint donation_donor_fk foreign key (donor_id) references bloodbank.donor (id),
	constraint donation_volume_chk check (volume_ml between 200 and 800),
	constraint donation_result_chk check (result in ('ACCEPTED', 'REJECTED'))
);

select core.create_table_metadata('bloodbank.donation');
create index donation_donor_idx on bloodbank.donation (donor_id) where (sys_status = 'A');
--

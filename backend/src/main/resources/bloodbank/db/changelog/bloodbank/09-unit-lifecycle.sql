--liquibase formatted sql

--changeset ite4120:bloodbank-09-unit-lifecycle
--comment Add quarantine and discard workflow states
alter table bloodbank.blood_unit drop constraint blood_unit_status_chk;
alter table bloodbank.blood_unit
	add constraint blood_unit_status_chk
	check (status in ('AVAILABLE', 'RESERVED', 'TRANSFUSED', 'QUARANTINED', 'TO_BE_DISCARDED', 'DISCARDED', 'EXPIRED'));

alter table bloodbank.unit_event drop constraint unit_event_type_chk;
alter table bloodbank.unit_event
	add constraint unit_event_type_chk
	check (event_type in (
		'DONATED', 'AVAILABLE', 'RESERVED', 'TRANSFUSED', 'EXPIRED', 'DISCARDED',
		'QUARANTINED', 'TO_BE_DISCARDED', 'RESTORED', 'RETURNED', 'LOW_VOLUME', 'COOLDOWN_STARTED', 'DISCARD_CONFIRMED'));

alter table bloodbank.donation drop constraint donation_result_chk;
alter table bloodbank.donation
	add constraint donation_result_chk check (result in ('ACCEPTED', 'REJECTED', 'LOW_VOLUME'));
alter table bloodbank.donation drop constraint donation_volume_chk;
alter table bloodbank.donation
	add constraint donation_volume_chk check (volume_ml between 1 and 2000);
--

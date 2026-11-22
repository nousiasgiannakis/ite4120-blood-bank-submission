--liquibase formatted sql

--changeset ite4120:bloodbank-16-presentation-settings
--comment Persist shared Blood Bank settings transactionally
create table bloodbank.settings (
	id                  int not null,
	shelf_life_days     int not null,
	minimum_donation_ml int not null,
	maximum_donation_ml int not null,
	cooldown_days       int not null,
	recent_warning_days int not null,
	simulated_date      date not null,
	rows_per_page       int not null,
	sys_status          char(1),
	sys_version         int,
	sys_created_at      timestamptz,
	sys_created_by      text,
	sys_modified_at     timestamptz,
	sys_modified_by     text,
	constraint settings_pk primary key (id),
	constraint settings_singleton_chk check (id = 1),
	constraint settings_shelf_chk check (shelf_life_days between 1 and 365),
	constraint settings_volume_chk check (minimum_donation_ml >= 1 and minimum_donation_ml <= maximum_donation_ml and maximum_donation_ml <= 2000),
	constraint settings_cooldown_chk check (cooldown_days between 1 and 365),
	constraint settings_warning_chk check (recent_warning_days between 1 and 365),
	constraint settings_page_chk check (rows_per_page between 1 and 100)
);

select core.create_table_metadata('bloodbank.settings');
--

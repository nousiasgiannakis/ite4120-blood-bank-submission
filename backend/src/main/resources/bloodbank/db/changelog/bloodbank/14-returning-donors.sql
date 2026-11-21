--liquibase formatted sql

--changeset ite4120:bloodbank-14-returning-donors context:demo
--comment Add fictional donors with old donation attempts for a ready-to-donate presentation
insert into bloodbank.donor (donor_code, display_name, blood_type_code)
select v.donor_code, v.display_name, v.blood_type_code
  from (values
	  ('D-113', 'Eve Parn', 'A_POS'),
	  ('D-114', 'Mait Ruut', 'O_NEG')
  ) as v(donor_code, display_name, blood_type_code);

insert into bloodbank.donation (donor_id, donated_on, volume_ml, result)
select d.id, current_date - v.days_ago, v.volume_ml, 'REJECTED'
  from (values
	  ('D-113', 180, 450),
	  ('D-114', 240, 450)
  ) as v(donor_code, days_ago, volume_ml)
  join bloodbank.donor d on d.donor_code = v.donor_code;

--

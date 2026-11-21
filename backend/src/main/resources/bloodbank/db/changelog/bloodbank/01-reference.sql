--liquibase formatted sql

--changeset ite4120:bloodbank-01-reference
--comment Blood type reference table
create table bloodbank.blood_type (
	code                text not null,
	name                text not null,
	constraint blood_type_pk primary key (code)
);

insert into bloodbank.blood_type (code, name) values
	('O_NEG', 'O negative'), ('O_POS', 'O positive'),
	('A_NEG', 'A negative'), ('A_POS', 'A positive'),
	('B_NEG', 'B negative'), ('B_POS', 'B positive'),
	('AB_NEG', 'AB negative'), ('AB_POS', 'AB positive')
on conflict do nothing;
--

--liquibase formatted sql

--changeset ite4120:bloodbank-schema
--comment Create the bloodbank schema
create schema if not exists bloodbank;
--

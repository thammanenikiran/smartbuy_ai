-- V3__add_email_verified_column.sql
-- Add separate email verification tracking column while preserving existing user records and active/phone_verified state.
ALTER TABLE users ADD COLUMN email_verified BIT(1) NOT NULL DEFAULT 0;

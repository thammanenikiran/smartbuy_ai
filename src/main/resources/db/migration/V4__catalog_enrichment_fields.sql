-- V4__catalog_enrichment_fields.sql
-- Add optional category image URL and brand official website columns (MySQL 8.0 & H2 compatible)

ALTER TABLE categories ADD COLUMN image_url VARCHAR(500) NULL;
ALTER TABLE brands ADD COLUMN website VARCHAR(255) NULL;

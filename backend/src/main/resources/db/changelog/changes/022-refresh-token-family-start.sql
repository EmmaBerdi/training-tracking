--liquibase formatted sql

-- When the login behind a token family happened. Rotation gives each token a fresh
-- app.jwt.refresh-token-ttl, so without a fixed start a family that keeps refreshing — a stolen copy
-- included — never ends; no token outlives family_started_at + app.jwt.max-session-lifetime
-- (RFC 9700 §4.14.2).
--
-- Existing families start at their oldest token still stored. The nightly cleanup has already
-- deleted older expired ones, so that start errs late, and nobody is signed out by this change.

--changeset emmaberdi:022-refresh-token-family-start splitStatements:true endDelimiter:; dbms:postgresql
--comment Start of the login a refresh-token family belongs to, for capping its total lifetime.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'refresh_token' AND column_name = 'family_started_at'

ALTER TABLE refresh_token
    ADD COLUMN family_started_at TIMESTAMPTZ;

UPDATE refresh_token t
SET family_started_at = (SELECT min(f.created_at) FROM refresh_token f WHERE f.family_id = t.family_id);

ALTER TABLE refresh_token
    ALTER COLUMN family_started_at SET NOT NULL;

--rollback ALTER TABLE refresh_token DROP COLUMN IF EXISTS family_started_at;

--liquibase formatted sql

-- A token family is the chain of refresh tokens one login rotates through; rotated_at marks the
-- tokens that were swapped for a newer one, as opposed to ones ended by a logout. A rotated token
-- that comes back has been copied, so its whole family is revoked (RFC 9700 §4.14.2). Every token
-- already stored starts a family of its own, so nobody is signed out by this change.

--changeset emmaberdi:017-refresh-token-family splitStatements:true endDelimiter:; dbms:postgresql
--comment Token family and rotation time of refresh tokens, for detecting a reused rotated token.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'refresh_token' AND column_name = 'family_id'

-- A volatile default is evaluated per existing row, which gives each one its own family; dropping it
-- afterwards makes a token the app saves without a family fail instead of silently starting one.
ALTER TABLE refresh_token
    ADD COLUMN family_id  UUID NOT NULL DEFAULT gen_random_uuid(),
    ADD COLUMN rotated_at TIMESTAMPTZ;

ALTER TABLE refresh_token ALTER COLUMN family_id DROP DEFAULT;

CREATE INDEX idx_refresh_token_family ON refresh_token(family_id);

--rollback DROP INDEX IF EXISTS idx_refresh_token_family;
--rollback ALTER TABLE refresh_token DROP COLUMN IF EXISTS rotated_at, DROP COLUMN IF EXISTS family_id;

--liquibase formatted sql

-- The browser a refresh token was issued to, so the account page can tell its sessions apart. For
-- display only, never checked: the client sends whatever it likes. Every issued token stores it, so
-- sessions from before this change get theirs at their next refresh.

--changeset emmaberdi:028-refresh-token-user-agent splitStatements:true endDelimiter:; dbms:postgresql
--comment User-Agent header of the request a refresh token was issued for.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'refresh_token' AND column_name = 'user_agent'

ALTER TABLE refresh_token
    ADD COLUMN user_agent VARCHAR(256);

--rollback ALTER TABLE refresh_token DROP COLUMN IF EXISTS user_agent;

-- A user deleting their own account gets a grace period: the account is locked at once and only
-- removed by the nightly cleanup once deletion_due_at has passed, so a mailed link can still undo a
-- deletion someone else triggered with a stolen password.

--changeset emmaberdi:028-user-deletion-pending splitStatements:true endDelimiter:; dbms:postgresql
--comment Account status deletion_pending and the time its data is removed.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'user' AND column_name = 'deletion_due_at'

ALTER TABLE "user"
    ADD COLUMN deletion_due_at TIMESTAMPTZ,
    DROP CONSTRAINT chk_user_status,
    ADD CONSTRAINT chk_user_status CHECK (status IN ('invited', 'active', 'deactivated', 'deletion_pending')),
    ADD CONSTRAINT chk_user_deletion_due CHECK ((status = 'deletion_pending') = (deletion_due_at IS NOT NULL));

--rollback ALTER TABLE "user" DROP CONSTRAINT IF EXISTS chk_user_deletion_due, DROP CONSTRAINT IF EXISTS chk_user_status, ADD CONSTRAINT chk_user_status CHECK (status IN ('invited', 'active', 'deactivated')), DROP COLUMN IF EXISTS deletion_due_at;

-- Hashed like invitation tokens: 32 random bytes, so a plain SHA-256 is enough. A link runs out with
-- the grace period; restoring deletes the account's links.

--changeset emmaberdi:028-account-restore-token splitStatements:true endDelimiter:; dbms:postgresql
--comment Hashed one-time links that undo a pending account deletion.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'account_restore_token'

CREATE TABLE account_restore_token (
    id         BIGSERIAL    PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES "user"(id) ON DELETE CASCADE,
    token_hash VARCHAR(255) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_account_restore_token_user ON account_restore_token(user_id);

--rollback DROP TABLE IF EXISTS account_restore_token;

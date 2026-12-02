--liquibase formatted sql

-- Counts the saves of a user's plan and logs. A client sends the revision its edits are based on,
-- and PUT /api/state refuses one that is behind, so a device that was offline for a while can't
-- overwrite what another device saved in the meantime.

--changeset emmaberdi:015-user-state-revision splitStatements:true endDelimiter:; dbms:postgresql
--comment Save counter of each user's plan and logs, for rejecting saves based on an old state.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'user' AND column_name = 'state_revision'

ALTER TABLE "user"
    ADD COLUMN state_revision BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_user_state_revision CHECK (state_revision >= 0);

--rollback ALTER TABLE "user" DROP CONSTRAINT IF EXISTS chk_user_state_revision, DROP COLUMN IF EXISTS state_revision;

--liquibase formatted sql

-- A subscribable .ics link per account, so planned sessions show up in Proton, Google or Apple
-- Calendar. Those calendars fetch the feed from their own servers and can't send a login, so the URL
-- itself is the credential: a 32-byte random token, stored as a SHA-256 hash like invitation's.
--
-- One feed per account. Making a new link replaces the row, which is what revokes the old URL.

--changeset emmaberdi:015-calendar-feed splitStatements:true endDelimiter:; dbms:postgresql
--comment Hashed tokens of the per-account calendar feed links.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'calendar_feed'

CREATE TABLE calendar_feed (
    id         BIGSERIAL    PRIMARY KEY,
    user_id    BIGINT       NOT NULL UNIQUE REFERENCES "user"(id) ON DELETE CASCADE,
    token_hash VARCHAR(255) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

--rollback DROP TABLE IF EXISTS calendar_feed;

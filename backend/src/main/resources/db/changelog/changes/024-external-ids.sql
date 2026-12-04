--liquibase formatted sql

-- The id a row is known by outside the backend. The BIGSERIAL keys count up, so handing them out
-- tells a client how many users or rows exist and invites guessing its neighbours'; the API, the
-- access token and the client only ever see this random UUID, and the bigint keys stay internal.
--
-- The default stays on (unlike family_id in 017): seeded rows such as the global session types are
-- inserted by SQL, not by the app. A volatile default gives every existing row its own value.

--changeset emmaberdi:024-external-ids splitStatements:true endDelimiter:; dbms:postgresql
--comment Random external ids for every row the API exposes.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'user' AND column_name = 'external_id'

ALTER TABLE "user"           ADD COLUMN external_id UUID NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE session_type     ADD COLUMN external_id UUID NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE planned_session  ADD COLUMN external_id UUID NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE recurring_rule   ADD COLUMN external_id UUID NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE interval_timer   ADD COLUMN external_id UUID NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE library_exercise ADD COLUMN external_id UUID NOT NULL DEFAULT gen_random_uuid();

ALTER TABLE "user"           ADD CONSTRAINT uq_user_external_id             UNIQUE (external_id);
ALTER TABLE session_type     ADD CONSTRAINT uq_session_type_external_id     UNIQUE (external_id);
ALTER TABLE planned_session  ADD CONSTRAINT uq_planned_session_external_id  UNIQUE (external_id);
ALTER TABLE recurring_rule   ADD CONSTRAINT uq_recurring_rule_external_id   UNIQUE (external_id);
ALTER TABLE interval_timer   ADD CONSTRAINT uq_interval_timer_external_id   UNIQUE (external_id);
ALTER TABLE library_exercise ADD CONSTRAINT uq_library_exercise_external_id UNIQUE (external_id);

--rollback ALTER TABLE library_exercise DROP COLUMN IF EXISTS external_id;
--rollback ALTER TABLE interval_timer DROP COLUMN IF EXISTS external_id;
--rollback ALTER TABLE recurring_rule DROP COLUMN IF EXISTS external_id;
--rollback ALTER TABLE planned_session DROP COLUMN IF EXISTS external_id;
--rollback ALTER TABLE session_type DROP COLUMN IF EXISTS external_id;
--rollback ALTER TABLE "user" DROP COLUMN IF EXISTS external_id;

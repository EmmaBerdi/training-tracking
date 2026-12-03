--liquibase formatted sql

-- Warm-up sets: ramp-up sets logged before the working sets, which stats, records and prefill leave
-- out. The plan says how many an exercise has (exercise.warmup_sets); each logged set says which
-- kind it is (session_value.kind).
--
-- kind joins the primary key, so warm-up and working sets each number from 0. Were warm-ups merely
-- flagged positions among the working sets, adding one would shift every working set by one, and
-- set i would no longer be compared with set i of the last workout. Every row already stored is a
-- working set, which the default records.

--changeset emmaberdi:019-warmup-sets splitStatements:true endDelimiter:; dbms:postgresql
--comment Planned warm-up sets per exercise and the kind of each logged set.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'session_value' AND column_name = 'kind'

ALTER TABLE exercise
    ADD COLUMN warmup_sets SMALLINT NOT NULL DEFAULT 0
        CONSTRAINT chk_exercise_warmup_sets CHECK (warmup_sets BETWEEN 0 AND 10);

ALTER TABLE session_value
    ADD COLUMN kind VARCHAR(8) NOT NULL DEFAULT 'work'
        CONSTRAINT chk_session_value_kind CHECK (kind IN ('work', 'warmup'));

ALTER TABLE session_value
    DROP CONSTRAINT session_value_pkey,
    ADD PRIMARY KEY (session_id, exercise_id, side, kind, set_index);

--rollback DELETE FROM session_value WHERE kind = 'warmup';
--rollback ALTER TABLE session_value DROP CONSTRAINT session_value_pkey, ADD PRIMARY KEY (session_id, exercise_id, side, set_index);
--rollback ALTER TABLE session_value DROP COLUMN IF EXISTS kind;
--rollback ALTER TABLE exercise DROP COLUMN IF EXISTS warmup_sets;

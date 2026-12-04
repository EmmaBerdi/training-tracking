--liquibase formatted sql

-- The rest after each set of an exercise done on its own, which the app counts down once a set is
-- logged with another still to come. 0 runs no rest timer. An exercise in a superset or circuit
-- rests after each round instead, by exercise_group.rest_sec; this value then lies unused.

--changeset emmaberdi:025-exercise-rest splitStatements:true endDelimiter:; dbms:postgresql
--comment Rest time after each set of an exercise.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'exercise' AND column_name = 'rest_sec'

ALTER TABLE exercise
    ADD COLUMN rest_sec SMALLINT NOT NULL DEFAULT 0
        CONSTRAINT chk_exercise_rest_sec CHECK (rest_sec BETWEEN 0 AND 600);

--rollback ALTER TABLE exercise DROP COLUMN IF EXISTS rest_sec;

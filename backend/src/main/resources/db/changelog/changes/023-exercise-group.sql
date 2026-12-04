--liquibase formatted sql

-- Supersets and circuits: exercises of one block done in turns, one set each, round after round.
-- A group belongs to its block and goes with it, like exercise_step goes with its exercise; it is
-- named by a client-generated key rather than its surrogate row, because PUT /api/state recreates
-- every plan row on each save. rest_sec is the pause after each round; NULL runs no rest timer.
--
-- Members reference their group through (block_id, group_key), so an exercise can only join a
-- group of its own block. That the members sit next to each other and share one set count is up to
-- the editor and StateService; neither is something a constraint can say.

--changeset emmaberdi:023-exercise-group splitStatements:true endDelimiter:; dbms:postgresql
--comment Groups of exercises within a block, done in turns.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'exercise_group'

CREATE TABLE exercise_group (
    block_id  BIGINT      NOT NULL REFERENCES block(id) ON DELETE CASCADE,
    position  INT         NOT NULL CHECK (position >= 0),
    group_key VARCHAR(32) NOT NULL,
    rest_sec  SMALLINT    CONSTRAINT chk_exercise_group_rest CHECK (rest_sec BETWEEN 0 AND 600),
    PRIMARY KEY (block_id, position),
    CONSTRAINT uq_exercise_group_key UNIQUE (block_id, group_key)
);

ALTER TABLE exercise ADD COLUMN group_key VARCHAR(32);
ALTER TABLE exercise ADD CONSTRAINT fk_exercise_group
    FOREIGN KEY (block_id, group_key) REFERENCES exercise_group(block_id, group_key);

--rollback ALTER TABLE exercise DROP CONSTRAINT IF EXISTS fk_exercise_group;
--rollback ALTER TABLE exercise DROP COLUMN IF EXISTS group_key;
--rollback DROP TABLE IF EXISTS exercise_group;

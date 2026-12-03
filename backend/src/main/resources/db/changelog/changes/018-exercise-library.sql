--liquibase formatted sql

-- Exercises to pick from instead of typing each one in. Picking one copies it into the plan as an
-- ordinary exercise row, so nothing here is ever referenced by the plan: PUT /api/state recreates
-- every exercise row on each save, and an entry edited or deleted later must not change anyone's
-- plan, history or progression.
--
-- Scoped like session_type: user_id IS NULL is a built-in entry everyone sees, user_id = X is one
-- user's own, seen by others only when its visibility is 'shared'.
--
-- source names where a built-in entry came from, and source_ref its id there, so the importer can
-- update the rows of a newer snapshot in place instead of inserting them again. Imported rows are
-- kept in sync from the snapshot on startup rather than inserted here, because a deployed changeset
-- can't be edited and the dataset could then never be updated.
--
-- type leaves out 'interval': an interval exercise runs a timer, and timers belong to one user.

--changeset emmaberdi:018-exercise-library splitStatements:true endDelimiter:; dbms:postgresql
--comment Built-in and user-created exercises to copy into a plan.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'library_exercise'

CREATE TABLE library_exercise (
    id          BIGSERIAL    PRIMARY KEY,
    user_id     BIGINT       REFERENCES "user"(id) ON DELETE CASCADE,
    visibility  VARCHAR(16)  NOT NULL DEFAULT 'private'
                    CONSTRAINT chk_library_exercise_visibility CHECK (visibility IN ('private', 'shared')),
    source      VARCHAR(32)  NOT NULL DEFAULT 'user'
                    CONSTRAINT chk_library_exercise_source CHECK (source IN ('user', 'free-exercise-db')),
    source_ref  VARCHAR(128),
    name        VARCHAR(255) NOT NULL,
    type        VARCHAR(16)  NOT NULL
                    CONSTRAINT chk_library_exercise_type CHECK (type IN ('kg','band','sek','bw','cm','m','min','kcal')),
    uni         BOOLEAN      NOT NULL DEFAULT FALSE,
    block_kind  VARCHAR(32)
                    CONSTRAINT chk_library_exercise_block_kind
                    CHECK (block_kind IN ('huefte', 'skill', 'kraft', 'explosiv', 'core', 'ausdauer')),
    sets        INT          CONSTRAINT chk_library_exercise_sets CHECK (sets BETWEEN 0 AND 99),
    reps        VARCHAR(64),
    description TEXT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    -- An imported row is built-in and knows its id in the dataset; a user's row has neither.
    CONSTRAINT chk_library_exercise_origin CHECK (
        (source = 'user' AND source_ref IS NULL) OR
        (source <> 'user' AND source_ref IS NOT NULL AND user_id IS NULL)
    )
);

CREATE UNIQUE INDEX uq_library_exercise_global_name ON library_exercise (lower(name)) WHERE user_id IS NULL;
CREATE UNIQUE INDEX uq_library_exercise_user_name   ON library_exercise (user_id, lower(name)) WHERE user_id IS NOT NULL;
CREATE UNIQUE INDEX uq_library_exercise_source_ref  ON library_exercise (source, source_ref) WHERE source_ref IS NOT NULL;
CREATE INDEX idx_library_exercise_user ON library_exercise (user_id);

--rollback DROP TABLE IF EXISTS library_exercise;

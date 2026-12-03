--liquibase formatted sql

-- Setup photos on a user's own library entry, in order, like exercise_image_link for a plan
-- exercise. The images are the owner's own exercise_image rows: saving an entry from the plan
-- reuses the plan exercise's photos instead of storing them twice.
--
-- Nobody else ever reads these rows' images. Picking someone else's entry copies the bytes into
-- the picker's own exercise_image rows (LibraryExerciseService#pick), so GET /api/exercise-images
-- stays scoped to the owner exactly as before. The orphan sweep counts a reference from here like
-- one from the plan, so a photo stays as long as either still shows it.

--changeset emmaberdi:020-library-exercise-image splitStatements:true endDelimiter:; dbms:postgresql
--comment Ordered setup photos of a user's own library entry.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'library_exercise_image'

CREATE TABLE library_exercise_image (
    library_exercise_id BIGINT NOT NULL REFERENCES library_exercise(id) ON DELETE CASCADE,
    position            INT    NOT NULL CHECK (position >= 0),
    -- CASCADE like exercise_image_link: a vanished image leaves no gap in the list behind it.
    image_id            UUID   NOT NULL REFERENCES exercise_image(id) ON DELETE CASCADE,
    PRIMARY KEY (library_exercise_id, position)
);

CREATE INDEX idx_library_exercise_image_image ON library_exercise_image(image_id);

--rollback DROP TABLE IF EXISTS library_exercise_image;

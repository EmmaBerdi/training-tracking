--liquibase formatted sql

-- Photos of the built-in library exercises, which admins add. They belong to the library rather
-- than to the admin who uploaded them: user_id IS NULL. So they count against no one's quota, are
-- readable by every logged-in user like the entries they illustrate, and stay when an admin's
-- account is deleted.
--
-- Only built-in entries reference them, through library_exercise_image. A plan never does:
-- picking an entry copies them into the user's own rows (LibraryExerciseService#pick), and a plan
-- save still accepts only the user's own photos. Once no built-in entry shows one any more, it is
-- swept (ExerciseImageService#collectLibraryOrphans).

--changeset emmaberdi:021-library-photo splitStatements:true endDelimiter:; dbms:postgresql
--comment Ownerless photos for built-in library entries.
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'exercise_image' AND column_name = 'user_id' AND is_nullable = 'YES'

ALTER TABLE exercise_image
    ALTER COLUMN user_id DROP NOT NULL;

--rollback DELETE FROM exercise_image WHERE user_id IS NULL;
--rollback ALTER TABLE exercise_image ALTER COLUMN user_id SET NOT NULL;

# free-exercise-db snapshot

`exercises.json` is `dist/exercises.json` from
[yuhonas/free-exercise-db](https://github.com/yuhonas/free-exercise-db) at commit
`f00c92c7dcf1216a928a52c3706c7ce8e2f71ed5`, unchanged. The dataset is public domain
(Unlicense, see `LICENSE.md`).

`LibraryImporter` syncs it into `library_exercise` on every backend start: new entries are
inserted, changed ones updated by their `id`, and entries no longer in the file deleted. Plans
hold copies, so none of that touches anyone's plan.

To update, replace `exercises.json` with the file from a newer commit and change the commit above.
The images the dataset refers to are not included and must not be: their origin is unknown and
they are not royalty free (yuhonas/free-exercise-db#2, wrkout/exercises.json#305). Only the
exercise data is public domain.

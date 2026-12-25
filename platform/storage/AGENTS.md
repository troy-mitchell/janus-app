# Storage

What outlives the process: the steps of every watch this phone ever had (Room), and
the one watch it knows now (DataStore).

| File | Owns |
| --- | --- |
| `Storage.kt` | Opens both, and hands them out as the stores of `core:model` |
| `HistoryDatabase.kt`, `RoomHistoryStore.kt` | The steps of all watches, and where the copy of each one stands |
| `PreferencesKnownWatchStore.kt` | The known watch, and what it said last |

- Everything is `internal` but `Storage`, which `app` opens once.
- A page of steps and the cursor behind it are one transaction. A cursor that goes back
  within the same history takes the later buckets along: the watch's clock was
  set back, and the watch has dropped them too.
- Keep the steps for good: unpairing and another watch delete nothing.
- A day and an hour are those of the watch at that moment. They are computed when
  a bucket is stored, and asked for by index.
- A file that cannot be read is a watch that is not known, and no crash.
- Both files stay out of backups: `app/src/main/res/xml/data_extraction.xml`.

## Change the schema

Raise `HistoryDatabase.VERSION`, write the migration, build once and add the new file in
`schemas/`. `MigrationTest` opens a database of every version in there and finds its
steps again.

## Verification

`./gradlew :platform:storage:testDebugUnitTest`. The answers are compared with the
rule in a few lines, `InMemoryHistoryStore`. Change both together.

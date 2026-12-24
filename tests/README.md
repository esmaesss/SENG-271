# Tests: Requirements Evidence

This folder holds the tests that check whether the Department Course Timetable Management
System does what the assignment description (*Term Project – Department Course Timetable
Management System*) and the SRS v2 (`docs/requirements/SRSv2.docx`) require.

**Latest result: 66 of 66 checks passed** (CoreTest 41/41, UiTest 25/25).
Raw output: [`results/core-test-results.txt`](results/core-test-results.txt),
[`results/ui-test-results.txt`](results/ui-test-results.txt).

## Contents

| Path | What it is |
|---|---|
| `src/timetable/CoreTest.java` | **Headless acceptance tests.** Load data, run the scheduler, make manual edits through `TimetableEditor`, export files and generate the classroom-request email without opening a window. Hard constraints are checked twice: by the project's own `ConstraintChecker` and by independent checks written in the test, so a bug in the checker cannot hide a violation. |
| `src/timetable/UiTest.java` | **End-to-end Swing tests.** Opens the real `MainFrame` and uses it the way a coordinator would. It presses buttons, selects table rows, fills the Day / Start hour / Room dialogs, answers Yes/No dialogs, and reads what the window shows (dialog texts, calendar cells, tables, saved files). |
| `data/scenarios/` | Copies of `data/` with **exactly one deliberate change each**, plus three small purpose-built datasets for the search (see below). The real `data/` folder is never modified. |
| `results/` | Output of the latest run, plus screenshots of the window captured during UiTest. |
| `run-tests.ps1`, `run-tests.sh` | Compile the application and the tests together, run both suites, and save the results. |

## How to run

Requirements: JDK 17 or newer and a desktop session (UiTest opens a window for about 20 seconds;
do not click into it while it runs). From the project root:

```powershell
powershell -ExecutionPolicy Bypass -File tests\run-tests.ps1
```

```sh
sh tests/run-tests.sh
```

Compiled classes go to `build/test-classes` and files written by the tests go to
`build/test-output`. Both are ignored by git. Each suite exits with code 0 only when every check
passes.

## Scenario datasets

| Folder | The one change compared with `data/` | Used to show |
|---|---|---|
| `capacity-90` | `courses.csv`: SENG101 has **90** students instead of 65 (the largest room holds 80) | NO_ROOM classification and the classroom-request email |
| `fixed-time-conflict` | `constraints.txt`: SENG301-T fixed time **FRI 13:00-16:00** instead of WED; the instructor is unavailable on Friday | A mandatory request that conflicts with a hard constraint is reported, not forced |
| `invalid-input` | `courses.csv` line 5: theory hours **"three"**; `constraints.txt`: extra request for the unknown course **SENG999** | Invalid records are skipped with file name, line number and reason |
| `missing-rooms-file` | `rooms.csv` **deleted** | A missing file is reported and generation is refused without a crash |
| `headerless-csv` | `courses.csv` and `rooms.csv` **without their header line** | The first record is kept (BUG-03) |
| `missing-instructors-file` | `instructors.txt` **deleted** | The missing file is reported once as the root cause, not once per course (BUG-04) |

Purpose-built datasets (not copies of `data/`):

| Folder | Content | Used to show |
|---|---|---|
| `greedy-trap` | Two 4-hour Year 1 courses; one instructor is free only on Monday 10:00–14:00 | First-fit puts the other course on Monday morning and cannot place this one; backtracking moves it and places both |
| `overbooked-day` | Three 3-hour Year 1 courses whose instructors are all free only on Monday (9 hours in an 8-hour day) | The search proves that at most 2 of 3 fit and explains the real conflict |
| `forced-unique` | One 8-hour session, instructor free only on Monday, one classroom | Only one timetable exists, so no alternative is shown |

## Coverage of the assignment's suggested test scenarios (Section 9)

| # | Suggested scenario | Covered by | Result |
|---|---|---|---|
| 1 | Successful automatic assignment | C02, T2 | PASS |
| 2 | Instructor conflict | C10, T4 | PASS |
| 3 | Room conflict | C11, T5 | PASS |
| 4 | Year-group conflict | C12, T6 | PASS |
| 5 | Insufficient room capacity | C13, C24, T14 | PASS |
| 6 | Instructor unavailability | C15, T7 | PASS |
| 7 | Mandatory fixed-time request | C03, C16, C27, T2, T8, T16 | PASS |
| 8 | Laboratory after theory | C07, C19, T10 | PASS |
| 9 | Alternative time slot / room selection | C09, T2b, C35, C38, C41, T4b, T19 | PASS |
| 10 | Classroom shortage (NO_ROOM) | C24, T14 | PASS |
| 11 | Classroom request email | C25, C26, T15 | PASS |
| 12 | Invalid input data / missing file | C28, C29, T17, T18 | PASS |
| 13 | Manual modification (valid change, remove, assign) | C21, C22, T11, T12 | PASS |
| 14 | No hard-constraint violation in the final timetable | C04, C05 | PASS |

## Coverage of the constraints

| Code | Constraint | Automatic scheduling | Manual edit rejected |
|---|---|---|---|
| HC-01 | Instructor teaches one session at a time | C04, C05 | C10, T4 |
| HC-02 | Room holds one session at a time | C04, C05 | C11, T5 |
| HC-03 | Year group has one session at a time | C04, C05 | C12, T6 |
| HC-04 | Monday–Friday, 09:00–17:00 | C04, C05 | C17 |
| HC-05 | Room capacity ≥ student count | C05, C24, T14 | C13 |
| HC-06 | Correct room type (classroom / laboratory) | C05 | C14 |
| HC-07 | Instructor availability | C05, C27, T16 | C15, T7 |
| HC-08 | Mandatory fixed time | C03 | C16, T8 |
| HC-09 | Room availability | C05 | C18, T9 |
| MR-01 | Mandatory specific room | C06 | C14 |
| SC-01 | Laboratory after theory (warning only) | C07 | C19, C20, T10 |
| SC-02 | Preferred time / room | C06 | – |

## Coverage of SRS v2 requirements

| SRS requirement | Covered by |
|---|---|
| FR-01, FR-03, FR-04, FR-05, FR-09 – read the four input files and show counts | C01, T1 |
| FR-02, FR-07, FR-08, FR-11 – skip invalid records with file, line and reason | C28, T17 |
| FR-06 – report a missing input file | C29, T18 |
| FR-14 – a theory and a laboratory session per course | C02 (6 courses → 11 sessions) |
| FR-18, FR-21, FR-26 – generate the weekly timetable | C02, T2, C29/T18 (refused without valid data) |
| FR-19, FR-32 – fixed-time sessions first and at their fixed time | C03, T2, C16, T8 |
| FR-22, NFR-05 – no assignment violates a hard constraint | C04, C05 |
| FR-23 – try alternative slots and rooms | C09, T2b, C35, C38, C41, T4b, T19 |
| FR-25 – prefer slots without soft warnings | C07 |
| FR-27, FR-38, FR-39 – unscheduled sessions with NO_ROOM / CONSTRAINT and a reason code | C24, C27, T14, T16, C36, C37, T20 |
| FR-28 – generation log and summary | T2, T2b |
| FR-30 – deterministic result | C08 |
| FR-31, FR-33 – mandatory and preferred special requests | C06 |
| FR-36 – mandatory request that cannot be satisfied is reported | C27, T16 |
| FR-40, FR-50 – classroom request offers only NO_ROOM sessions | T15 |
| FR-41, FR-42, FR-56 – weekly calendar with year filter and detailed session list | T3, T3b, T3c |
| FR-43, FR-57 – unscheduled sessions screen | T12, T14, T16 |
| FR-44 – change day, start time and room | C21, T11 |
| FR-45, FR-46, NFR-06 – reject an invalid manual change and keep the assignment | C10–C18, T4–T9 |
| FR-47 – soft warnings need confirmation | C19, C20, T10 |
| FR-48, FR-49 – remove an assignment, assign an unscheduled session | C22, T12 |
| FR-51, FR-52, FR-53, FR-54 – email draft content, suggested time, save | C25, C26, T15, C30, C31 |
| FR-58, FR-59 – export timetable.txt and timetable.csv | C23, T13 |
| FR-60, FR-62, NFR-02 – Swing interface with navigation and feedback dialogs | T0, T1 and every UiTest dialog |
| NFR-01 – no termination on bad or missing input | C28, C29, T17, T18 |
| NFR-07 – Java 17+ with standard libraries only | the suites compile and run with plain `javac`/`java` and no extra libraries |
| NFR-09 – messages carry the constraint code | every rejection check asserts the HC/SC code |

Not covered automatically: FR-10 (duplicate identifiers), FR-12 (reload clears the timetable),
FR-55 (message when there is no NO_ROOM session) and NFR-03 (performance, no numeric target
in the SRS).

## Checks added with the backtracking update

| Check | What it shows |
|---|---|
| C30 | Theory and lab classroom requests of one course go to separate files (`classroom_request_SENG101-T.txt`, `..._SENG101-L.txt`) |
| C31 | The suggested times for the theory and lab of one course do not overlap, and the lab comes after the theory |
| C32 | CSV files without a header line keep their first record |
| C33 | A missing `instructors.txt` gives one root-cause message instead of one per course |
| C34 | With no conflict the search keeps the first-fit result (sample data unchanged) |
| C35 | `greedy-trap`: first-fit places 1 of 2 sessions, backtracking places both, with no hard-constraint violation |
| C36 | `overbooked-day`: the search proves that no timetable places more than 2 of 3 and explains the conflict |
| C37 | Unscheduled sessions carry a root cause and what would help |
| C38 | Sample data: 5 alternative timetables, each valid (independent checks), distinct, ranked by soft warnings and the same on every run |
| C39 | `forced-unique`: no alternative is shown, and the summary says the search was exhaustive |
| C40 | Applying an alternative works and the previous timetable stays in the list |
| C41 | Every listed valid move of a session passes all hard constraints |
| T4b | A rejected manual edit lists valid options in the dialog |
| T19 | The Alternative timetables screen lists 5 alternatives; applying one changes the timetable and keeps 5 in the list |
| T20 | Selecting an unscheduled session shows its root cause and what would help |

## Manual check with the mouse

In addition to the automated run, T5 (room conflict, HC-02) and T7 (instructor unavailable on
Friday, HC-07) were repeated by hand in the running application, using the mouse and the real
dialogs. Both changes were rejected with the same messages that UiTest asserts, and the
timetable stayed unchanged.

## Notes

- Screenshots are drawn off-screen, so the long window title may look cut off ("Managemen").
  In the real window the title is shown in full.
- UiTest reads the window's timetable object only to confirm what the screen shows (for example,
  that a rejected edit left the session in place). Every action goes through the user interface.

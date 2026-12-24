# Update — Backtracking search, root-cause explanations and alternative timetables

**Team:** [Team XX] · **Branch:** `main` · **Commits:** see `git log` (the commits after `5c7a15b`) · **Date:** 24.12.2026

## Implemented in this version

| Requirement / constraint | What works now | Menu option / screen |
| --- | --- | --- |
| FR-21, FR-22, FR-23 | Backtracking search with forward checking replaces the single first-fit pass; it moves earlier sessions when a later one has no place | Generate timetable |
| FR-27, FR-38, FR-39, NFR-09 | Each unscheduled session has a rule code, a root cause, the facts behind it and what would help | Unscheduled & warnings (select a row) |
| FR-23 | Up to five alternative timetables that satisfy every hard constraint, ranked by soft warnings; none shown when the timetable is forced | Alternative timetables |
| FR-23, FR-44 | Valid moves for a selected session; a rejected edit suggests valid options | Weekly timetable → Valid moves for selected |
| FR-52, FR-54 | Classroom requests saved per session; suggested times chosen together for all NO_ROOM sessions | Classroom request |
| FR-01, FR-06 | Header detection in CSV files; a missing file reported once as the root cause | Load input data |
| HC-01 … HC-09, MR-01, SC-01 … SC-03 | Unchanged rules; the search and the alternatives use the same `ConstraintChecker` | – |

## Changes since the previous version

- Classes added: `AlternativeTimetable`
- Classes or methods changed: `Scheduler` (new search, alternatives, `applyAlternative`, `validMoves`, joint `suggestSlot`),
  `ConstraintChecker` (split long lines, `timetableSoftWarnings`), `SchedulingProblem` (detail lines),
  `SchedulingReport` (search statistics), `DataLoader`, `EmailDraftGenerator`, `MainFrame`
- Bugs fixed:
  - BUG-01: the theory and lab classroom requests of one course were saved to the same file
  - BUG-02: suggested times for the theory and lab of one course could be the same
  - BUG-03: the first line of `courses.csv` and `rooms.csv` was always skipped, even without a header
  - BUG-04: a missing `instructors.txt` produced one "instructor not found" warning per course
- Repository: removed duplicate `.docx` files in `docs/` (identical copies remain in `docs/requirements/` and
  `docs/design/`) and the leftover `docs/README-TEMPLATE-NOT-PROVIDED.txt`; removed unused imports

## How to run and what to try

1. `javac -encoding UTF-8 -d out src/main/java/timetable/*.java` and `java -cp out timetable.Main`
2. Load input data → Generate timetable → open **Alternative timetables**, select a row, **Preview** or **Apply**
3. Temporarily replace the four files in `data/` with those in `tests/data/scenarios/greedy-trap`: the log shows
   "rearranged by backtracking" and both sessions are placed (restore `data/` afterwards)
4. With `tests/data/scenarios/capacity-90`, open **Unscheduled & warnings** and select `SENG101-T` to see the root cause

## Design changes

- [ ] No change to the class diagram or flowchart
- [x] Changed: the scheduling flowchart (backtracking loop, alternative search) and the class diagram
  (`AlternativeTimetable`) → updated in `docs/design/SDD-v3-Backtracking-Design-Update.md`
  (`class_diagram.dot`, `scheduling_flowchart.dot`, rendered to PNG and SVG)

## Test results

66 of 66 automated checks pass (CoreTest 41/41, UiTest 25/25). See `tests/README.md`.

## Known issues

- On large or over-booked inputs the search can stop at its node limit (200,000); the log then says the result is
  the best arrangement found, not a proven optimum.
- Generation runs on the Swing thread; an input that reaches the node limit can freeze the window for a few seconds.
- Sections and electives are not modelled, so all courses of one year group always count as clashing.

## Contributions

| Member | Work in this version | Number of commits |
| --- | --- | --- |
| [Name] | | |
| [Name] | | |

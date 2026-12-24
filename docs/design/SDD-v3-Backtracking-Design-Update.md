# SDD v3 — Backtracking Scheduler Design Update

**Project:** Department Course Timetable Management System  
**Related baseline:** SRS v2, SDD v1, SDD v2 (Swing UI design update)  
**Implementation language:** Java 17+  
**Change:** backtracking search, root-cause explanations, alternative timetables

## 1. Reason for this update

SDD v2 describes a first-fit (greedy) scheduler: each session takes the first valid slot and room, and a session
that finds none stays unscheduled even when moving an earlier session would have made room for it. This update
replaces that pass with a backtracking search, explains the root cause of every unscheduled session and lists
alternative timetables that also satisfy every hard constraint. Data formats, constraint IDs (HC-01..HC-09,
MR-01, SC-01..SC-03), file paths and the Swing screens of SDD v2 stay the same; one screen is added. The SDD v1
and SDD v2 files are preserved unchanged.

## 2. Class diagram

![Class diagram](class_diagram.png)

Source: [`class_diagram.dot`](class_diagram.dot) · vector version: [`class_diagram.svg`](class_diagram.svg)

| Layer | Classes | Changes in this version |
| --- | --- | --- |
| UI | `Main`, `MainFrame` | New *Alternative timetables* screen; *Why* panel under the unscheduled sessions; *Valid moves for selected*; a rejected edit suggests valid options |
| Input | `DataLoader`, `DataStore` | Header line of `courses.csv` / `rooms.csv` detected by content; a missing file is reported once as the root cause; unknown instructor ids grouped |
| Domain | `Course`, `Instructor`, `Room`, `Session`, `TimeSlot`, `Assignment`, `SpecialRequest`, `Timetable`, enums | Unchanged |
| Scheduling | `Scheduler`, `ConstraintChecker`, `Violation`, `SchedulingProblem`, `SchedulingReport`, `TimetableEditor`, **`AlternativeTimetable`**, `Scheduler.Move` | Backtracking search, explanations, alternatives, valid moves, joint classroom-request suggestions |
| Output | `TimetablePrinter`, `EmailDraftGenerator` | One classroom-request file per session (`classroom_request_SENG101-T.txt`) |

New or changed responsibilities:

- `Scheduler` — `generate()` runs the search, `explainImpossible` / `explainBlocked` / `noSuitableRoom` build the
  explanations, `findAlternatives()` searches for other timetables, `applyAlternative()` swaps the timetable,
  `validMoves()` lists hard-valid moves of one session, `suggestSlots()` chooses classroom-request times together.
- `AlternativeTimetable` — one complete set of assignments with its soft warnings and its differences from the
  timetable currently shown.
- `SchedulingProblem` — keeps the one-line reason and adds `details`: the root cause, the facts behind it and
  what would help.
- `SchedulingReport` — adds search statistics (`greedyPlaced`, `searchPlaced`, `searchNodes`, `searchComplete`).
- `ConstraintChecker` — adds `timetableSoftWarnings()`, the soft score of a whole timetable.

## 3. Scheduling flowchart

![Scheduling flowchart](scheduling_flowchart.png)

Source: [`scheduling_flowchart.dot`](scheduling_flowchart.dot) · vector version: [`scheduling_flowchart.svg`](scheduling_flowchart.svg)

### 3.1 Preparation

1. Sessions are created and ordered: mandatory fixed-time sessions by id, then student count (descending), course
   code, theory before lab.
2. For each session, `prepare` finds the suitable rooms (type, capacity, mandatory room) and the times that pass
   the checks that do not depend on other sessions (HC-04, HC-07, HC-08, HC-09).
3. A session with no room or no time even in an empty timetable is explained immediately (its cause is in the
   input data) and left out of the search.

### 3.2 Backtracking search

`dfs(i, unplaced)` is a depth-first branch and bound over the sessions in processing order.

- The options of a session are tried in the order of the old first-fit pass: fixed or preferred time first,
  slots without soft warnings first, the preferred room, then the smallest room that fits. The first branch of
  the search is therefore the old greedy pass, and any timetable greedy could build stays the same.
- HC-01, HC-02 and HC-03 are checked with occupancy tables per instructor, room and year group, so a placement
  and its undo are cheap.
- **Forward checking:** before trying the options of session *i*, the search counts the later sessions that
  already have no option left. If that number plus the sessions already left unplaced cannot beat the best
  arrangement found so far, the branch is cut.
- After all options of a session, the search also tries leaving it unplaced. The best leaf is the arrangement
  that places the most sessions; the search stops as soon as all sessions are placed.
- **Node limit:** 200,000 placements. The limit is counted, not timed, so the result is deterministic (FR-30).
  When the search ends before the limit, `searchComplete` is true and no arrangement can place more sessions.

### 3.3 Explanations

Each unscheduled session gets a `SchedulingProblem` with a rule code and detail lines:

| Situation | Type | Example reason | Root cause given |
| --- | --- | --- | --- |
| No room of the right type or size | NO_ROOM | `HC-05: no classroom with capacity >= 90` | Largest room of that type and the student count |
| Mandatory fixed time conflicts with availability | CONSTRAINT | `HC-07: mandatory fixed time FRI 13:00-16:00 — …` | The request and the instructor's unavailable periods |
| Every possible time taken by other sessions | CONSTRAINT / NO_ROOM | `HC-03: every possible time clashes with other sessions (…)` | Which sessions of the year group, instructor or rooms take each time, and whether the search proved that no arrangement does better |

The activity log is rebuilt in processing order. Sessions moved by the search are marked "rearranged by
backtracking" or "placed by backtracking", and `[SEARCH]` lines summarise the search.

### 3.4 Alternative timetables

1. Pass 0 searches in the normal order for one timetable whose session times differ from the current one. If it
   finishes without finding any, the current timetable is the only valid choice of times and no alternative is
   shown.
2. Otherwise: one pass per session that must leave its current time, then four shuffled passes with fixed seeds
   (10,000 nodes each). Timetables that differ only in rooms count as the same.
3. Up to five are kept: most sessions placed, then fewest soft warnings (SC-01..SC-03), then most different from
   the current timetable and from those already kept. Each lists its differences from the current timetable.
4. Applying an alternative recalculates problems and warnings; the replaced timetable takes its place in the
   list, so the coordinator can switch back.

## 4. Design rules retained

1. Java 17 or newer; Java standard library only; relative paths.
2. All hard checks are centralised in `ConstraintChecker`; the search, the alternatives, the valid moves and
   manual editing use the same rules.
3. A hard-constraint failure prevents an assignment; soft constraints only order the options and rank the
   alternatives.
4. A rejected manual change leaves the existing assignment unchanged.
5. Unscheduled sessions are classified as `NO_ROOM` or `CONSTRAINT`; only `NO_ROOM` is eligible for a classroom
   request.

## 5. Known limits

- On large or heavily over-booked inputs the search can reach its node limit; the log then says the result is the
  best arrangement found, not a proven optimum.
- Generation runs on the Swing event thread; an input that reaches the node limit can freeze the window for a few
  seconds.
- Sections and electives are not modelled: all courses of one year group always count as clashing.

## 6. Verification

`tests/run-tests.sh` (or `run-tests.ps1`) runs 66 checks: CoreTest 41, UiTest 25. The checks for this update are
C30–C41, T4b, T19 and T20, listed in [`tests/README.md`](../../tests/README.md).

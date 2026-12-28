<div align="center">

<h1>Department Course Timetable Management System</h1>

<p>
  <img src="https://readme-typing-svg.demolab.com?font=Inter&weight=500&size=19&duration=3200&pause=900&color=3165E8&center=true&vCenter=true&width=620&height=34&lines=Backtracking+weekly+timetable+generation;Nine+hard+constraints%2C+checked+on+every+change;Alternative+timetables+when+they+exist;Root-cause+explanations+for+unplaced+sessions" alt="Backtracking weekly timetable generation" />
</p>

<p>
  <img src="https://img.shields.io/badge/Java-17%2B-0B1F3A?style=flat-square&logo=openjdk&logoColor=white" alt="Java 17+" />
  <img src="https://img.shields.io/badge/UI-Java%20Swing-0B1F3A?style=flat-square" alt="Java Swing" />
  <img src="https://img.shields.io/badge/dependencies-none-0B1F3A?style=flat-square" alt="No external dependencies" />
  <a href="tests/README.md"><img src="https://img.shields.io/badge/tests-66%2F66%20passing-1F8A5B?style=flat-square" alt="66 of 66 tests passing" /></a>
  <img src="https://img.shields.io/badge/course-SENG%20271-3165E8?style=flat-square" alt="SENG 271" />
</p>

<p>
  A Java Swing desktop application that builds a weekly course timetable for a university
  department from four plain-text input files. It respects instructor, room and year-group
  constraints, backtracks when an early choice blocks a later session, explains the root cause of
  every session it cannot place, offers alternative timetables when they exist, and lets the
  coordinator adjust the result by hand without breaking any rule.
</p>

<p>
  <a href="#demo-video"><strong>Demo video</strong></a> &nbsp;·&nbsp;
  <a href="#getting-started"><strong>Getting started</strong></a> &nbsp;·&nbsp;
  <a href="#screenshots"><strong>Screenshots</strong></a> &nbsp;·&nbsp;
  <a href="#how-scheduling-works"><strong>How it works</strong></a> &nbsp;·&nbsp;
  <a href="tests/README.md"><strong>Test evidence</strong></a> &nbsp;·&nbsp;
  <a href="docs/"><strong>Documentation</strong></a>
</p>

<img src="docs/images/demo.gif" alt="Loading data, generating the timetable, browsing the calendar and a rejected manual edit" width="92%" />

<sub>Loading the sample data, generating the timetable, browsing the calendar and a manual edit rejected by HC-02.</sub>

</div>

<br>

## Demo video


https://github.com/user-attachments/assets/5d2a0715-30ab-446b-ba1d-c472528d185f



[![Demo video: the working application in under 4 minutes](docs/demo/demo-video-poster.png)](docs/demo/demo-video.mp4)

**[Watch the demo video (3 min 49 s, MP4)](docs/demo/demo-video.mp4)** · recorded from the real application,
with English captions and no narration. It shows, in order:

1. Loading the four input files
2. Automatic timetable generation, the activity log and a case that only backtracking can solve
3. Constraint checking: rejected edits with their rule code (HC-01, HC-07) and the suggested valid moves
4. Manual modification: a soft-warning confirmation, a valid move, removing and re-assigning a session
5. Alternative timetables: preview and apply
6. Unscheduled sessions with their root cause and the classroom request email (`capacity-90` scenario)

## Highlights

<table>
  <tr>
    <td width="50%" valign="top">
      <h4>Automatic scheduling with backtracking</h4>
      A deterministic search places fixed-time sessions first, orders the rest by class size and
      picks the smallest suitable room. When a session has no valid place, it backtracks and moves
      earlier sessions instead of giving up. Every decision is written to an activity log.
    </td>
    <td width="50%" valign="top">
      <h4>Constraint validation</h4>
      Nine hard constraints (HC-01 to HC-09) and the mandatory-room rule are checked both during
      generation and on every manual change. Soft constraints only raise warnings.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h4>Explainable results</h4>
      Unplaced sessions are classified as <code>NO_ROOM</code> or <code>CONSTRAINT</code>. Each one
      carries the rule code (<code>HC-05: no classroom with capacity &gt;= 90</code>), the root cause
      behind it (which sessions take every possible time, the largest room, an instructor's
      unavailability) and what would help.
    </td>
    <td valign="top">
      <h4>Safe manual editing</h4>
      Move, remove or assign sessions from the interface. A change that violates a hard constraint
      is rejected and the current assignment is kept; soft violations ask for confirmation.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h4>Classroom requests</h4>
      For a <code>NO_ROOM</code> session the application drafts a formal email to Student Affairs,
      with the student count, required room type and a time that keeps the instructor and year
      group free.
    </td>
    <td valign="top">
      <h4>Robust input handling</h4>
      Missing files and malformed records are reported with file name, line number and reason.
      A missing file is reported once as the root cause instead of one error per record. The
      application keeps running and skips only the invalid records.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <h4>Alternative timetables</h4>
      After generation, a second search looks for other timetables that also satisfy every hard
      constraint, ranks them by soft warnings and lets the coordinator preview or apply one. When
      the timetable is the only valid one, it says so and shows none.
    </td>
    <td valign="top">
      <h4>Valid moves on conflict</h4>
      For any scheduled session the application lists every time and room it could move to without
      breaking a hard constraint. A rejected manual edit suggests the first valid options.
    </td>
  </tr>
</table>

## Screenshots

<table>
  <tr>
    <td width="50%"><img src="docs/images/overview.png" alt="Overview screen" /></td>
    <td width="50%"><img src="docs/images/weekly-calendar.png" alt="Weekly calendar for all year groups" /></td>
  </tr>
  <tr>
    <td align="center"><sub><b>Overview</b> · counts, quick actions and the generation log</sub></td>
    <td align="center"><sub><b>Weekly calendar</b> · Monday to Friday, filterable by year group</sub></td>
  </tr>
  <tr>
    <td><img src="docs/images/edit-rejected.png" alt="Manual edit rejected by a hard constraint" /></td>
    <td><img src="docs/images/unscheduled.png" alt="Unscheduled sessions with reasons" /></td>
  </tr>
  <tr>
    <td align="center"><sub><b>Manual edit</b> · a room conflict is rejected and nothing changes</sub></td>
    <td align="center"><sub><b>Unscheduled sessions</b> · problem type and the rule that blocked them</sub></td>
  </tr>
</table>

<details>
<summary><b>More screenshots</b></summary>
<br>

| Session list | Classroom request draft |
| :---: | :---: |
| <img src="docs/images/session-list.png" alt="Detailed session list" /> | <img src="docs/images/classroom-request.png" alt="Classroom request email draft" /> |

<p align="center"><img src="docs/images/weekly-calendar-year2.png" alt="Weekly calendar filtered to Year 2" width="70%" /><br><sub>Weekly calendar filtered to Year 2</sub></p>

</details>

## Built with

<p>
  <a href="https://openjdk.org/"><img src="https://skillicons.dev/icons?i=java" height="44" alt="Java" /></a>&nbsp;
  <a href="https://www.jetbrains.com/idea/"><img src="https://skillicons.dev/icons?i=idea" height="44" alt="IntelliJ IDEA" /></a>&nbsp;
  <a href="https://git-scm.com/"><img src="https://skillicons.dev/icons?i=git" height="44" alt="Git" /></a>&nbsp;
  <a href="https://github.com/"><img src="https://skillicons.dev/icons?i=github" height="44" alt="GitHub" /></a>
</p>

Java 17 and the standard library only. The user interface is Java Swing, which ships with the
JDK, so there is nothing else to install.

## Getting started

**Requirements:** JDK 17 or newer.

From the repository root:

```bash
javac -encoding UTF-8 -d out src/main/java/timetable/*.java
java -cp out timetable.Main
```

Then, in the window: **Load input data → Load data from ./data**, followed by
**Generate timetable → Generate weekly timetable**.

<details>
<summary><b>Running from IntelliJ IDEA</b></summary>
<br>

1. Open the repository root folder in IntelliJ IDEA.
2. In **Project Structure**, set the project SDK to JDK 17 or newer.
3. Open `src/main/java/timetable/Main.java` and choose **Run 'Main.main()'**.

</details>

## How scheduling works

```mermaid
flowchart LR
    A[Load and validate<br/>input files] --> B[Create theory and<br/>laboratory sessions]
    B --> C{Any room and time<br/>that can ever fit?}
    C -- no --> G[Unscheduled with<br/>root cause]
    C -- yes --> D[Backtracking search:<br/>fixed-time first,<br/>then by student count]
    D --> E{Valid slot<br/>and room?}
    E -- yes --> F[Assign, check that every<br/>later session still fits]
    E -- no --> R[Backtrack: move an<br/>earlier session]
    R --> D
    F --> H[Best timetable:<br/>most sessions placed]
    H --> I[Search for alternative<br/>timetables]
    H --> G
    G --> J[Classroom request<br/>for NO_ROOM]
```

The search tries the options of each session in the same order as a simple first-fit pass:
fixed or preferred time first, slots without soft warnings before slots with warnings, the
preferred room, then the smallest room that fits. Its first branch is therefore that first-fit
pass, and the sample data gives the same timetable as before. When an early choice leaves a later
session without any place, the search backtracks; forward checking cuts such branches as soon as a
later session has no option left. If no complete timetable exists, it keeps the arrangement that
places the most sessions and, when the search finished, states that no arrangement places more.
A node limit (200,000) keeps generation fast and deterministic.

Every candidate passes the same `ConstraintChecker` that later validates manual edits, so automatic
and manual changes follow identical rules.

The full design, with the class diagram and the detailed flowchart, is in
[`docs/design/SDD-v3-Backtracking-Design-Update.md`](docs/design/SDD-v3-Backtracking-Design-Update.md).

**Alternatives.** A second search looks for other complete timetables: one pass in the normal
order, one pass per session that must leave its current time, and a few shuffled passes with fixed
seeds. Up to five timetables with different session times are kept, ranked by the number of soft
warnings (SC-01 to SC-03), then by how much they differ from the current one. The
*Alternative timetables* screen previews or applies one, and the replaced timetable stays in the
list. When the first pass ends without finding any, the timetable is the only valid choice of
times and no alternative is shown.

<details>
<summary><b>Constraint reference</b></summary>
<br>

| Code | Rule | Type |
| :--- | :--- | :---: |
| HC-01 | An instructor teaches one session at a time | Hard |
| HC-02 | A room holds one session at a time | Hard |
| HC-03 | A year group attends one session at a time | Hard |
| HC-04 | Sessions run Monday to Friday, 09:00–17:00 | Hard |
| HC-05 | Room capacity is at least the student count | Hard |
| HC-06 | Theory in a classroom, laboratory in the required laboratory type | Hard |
| HC-07 | The instructor is available | Hard |
| HC-08 | A mandatory fixed time is respected | Hard |
| HC-09 | The room is available | Hard |
| MR-01 | A mandatory specific room is respected | Hard |
| SC-01 | A laboratory comes after its theory session | Soft |
| SC-02 | Preferred times and rooms are used where possible | Soft |
| SC-03 | No idle gaps in a year group's day | Soft |

</details>

## Input and output

| Input file | Content |
| :--- | :--- |
| `data/courses.csv` | Courses, year, instructor, theory and laboratory hours, student count, laboratory type |
| `data/instructors.txt` | Instructors, assigned courses, unavailable and preferred periods |
| `data/rooms.csv` | Classrooms and laboratories, capacities, unavailable periods |
| `data/constraints.txt` | Mandatory and preferred special requests |

The file formats are described in Section 5 of the SRS. Exported files are written to `output/`:
`timetable.txt` (a weekly grid per year group with the report), `timetable.csv` (one row per
assignment) and `classroom_request_<session_id>.txt` (email drafts, one per session, for example
`classroom_request_SENG101-T.txt`).

`courses.csv` and `rooms.csv` may start with a header line; it is recognised by its content, so a
file without a header keeps its first record.

## Testing

The `tests/` folder contains 66 automated checks. 41 of them exercise the scheduling core
directly, and 25 drive the real Swing window: they press buttons, fill the edit dialogs and read
back what the screen shows. They include a scenario that first-fit cannot solve but backtracking
can, an over-booked day where the search proves the best possible result, and a forced timetable
with no alternative. Every check is mapped to the assignment's suggested test scenarios
and to the SRS v2 requirement it covers.

```powershell
powershell -ExecutionPolicy Bypass -File tests\run-tests.ps1
```

See [`tests/README.md`](tests/README.md) for the traceability tables and the latest results.

## Repository structure

```text
Seng-271/
├── src/main/java/timetable/   application source (UI, input, domain, scheduling, output)
├── data/                      sample input files
├── tests/                     automated tests, scenario datasets and results
├── docs/
│   ├── requirements/          SRS versions
│   ├── design/                SDD versions and diagram sources
│   ├── report/                final project report (.docx, .pdf)
│   ├── demo/                  demo video
│   ├── testing/               test plans
│   ├── version-notes/         release notes per code version
│   └── images/                screenshots used in this README
└── output/                    generated timetables and email drafts
```

## Versions

| Version | Tag | Date | Summary |
| :--- | :---: | :--- | :--- |
| Code v1 | `code-v1` | 05.11.2026 | Project skeleton, Swing layout, data loading and model classes |
| Code v2 | `code-v2` | – | – |
| Code v3 | `code-v3` | – | – |
| Code v4 | `code-v4` | – | – |
| Code v5 | `code-v5` | – | – |
| Code v6 | `code-v6` | – | – |
| Final | `final` | – | – |

## Known limitations

- **Search limit.** On large or heavily over-booked inputs the backtracking search can stop at its
  node limit; the log then says so, and the result is the best arrangement found, not a proven
  optimum.
- **Alternatives are a sample.** At most five alternatives are shown. Timetables that differ only
  in rooms are not counted as different.
- **No sections or electives.** The input has one group per course and year, so all courses of a
  year group count as clashing. Moving a single student to another section is not modelled.
- **Indivisible blocks.** Each theory or laboratory block is one continuous session on a single day.
- **Runs on the interface thread.** Generation usually takes well under a second, but an
  over-booked input that reaches the node limit can freeze the window for a few seconds.

## Documentation

| Document | Location |
| :--- | :--- |
| **Final project report** (SRS v3, SDD Final, diagrams, algorithm and limitations, tests, sample outputs) | [`docs/report/SENG271-Final-Project-Report.pdf`](docs/report/SENG271-Final-Project-Report.pdf) · [`.docx`](docs/report/SENG271-Final-Project-Report.docx) |
| Software Requirements Specification | [`docs/requirements/`](docs/requirements/) |
| Software Design Description | [`docs/design/`](docs/design/) |
| Test plans | [`docs/testing/`](docs/testing/) |
| Automated test evidence | [`tests/README.md`](tests/README.md) |
| Release notes | [`docs/version-notes/`](docs/version-notes/) |

## Team

| Name | GitHub |
| :--- | :--- |
| Esma Çalış | [@esmaesss](https://github.com/esmaesss) |
| Çağatay Temel | [@Cagatackle](https://github.com/Cagatackle) |

<br>

<div align="center">
  <sub>Developed for the SENG 271 term project.</sub>
</div>

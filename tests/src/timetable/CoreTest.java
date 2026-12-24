package timetable;

import java.nio.file.*;
import java.time.DayOfWeek;
import java.util.*;

/**
 * Headless acceptance tests for the scheduling core (no window is opened).
 *
 * <p>The tests load the project's sample data and the scenario datasets in
 * {@code tests/data/scenarios}, run the automatic scheduler, perform manual edits through
 * {@link TimetableEditor}, and check the results against the SRS and the assignment
 * description (Section 3 and Section 9 "Suggested Test Scenarios").
 *
 * <p>Hard constraints are verified twice: once with the project's own {@link ConstraintChecker}
 * and once with independent checks written in this file, so that a bug in the checker cannot hide
 * a violation.
 *
 * <p>Usage (from the project root, after compiling src/main/java and tests/src together):
 * {@code java -cp build/test-classes timetable.CoreTest .}
 */
public final class CoreTest {
    private static int passed = 0, failed = 0;
    private static Path root;

    public static void main(String[] args) throws Exception {
        root = Path.of(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize();
        System.out.println("=== CoreTest — headless acceptance tests (project root: .)");

        // ---------------------------------------------------------------- sample data
        Run sample = run(root.resolve("data"));

        check("C01", "Input files are loaded and counted", "FR-01, FR-03, FR-04, FR-05, FR-09",
                sample.summary.courses() == 6 && sample.summary.instructors() == 6 && sample.summary.rooms() == 6
                        && sample.summary.requests() == 5 && sample.summary.warnings().isEmpty() && sample.summary.errors().isEmpty(),
                "courses=" + sample.summary.courses() + " instructors=" + sample.summary.instructors() + " rooms=" + sample.summary.rooms()
                        + " requests=" + sample.summary.requests() + " warnings=" + sample.summary.warnings().size());

        check("C02", "Every session of the sample data is scheduled", "FR-14, FR-18, FR-21, FR-26 / Scenario 1",
                sample.timetable.all().size() == 11 && sample.report.problems.isEmpty(),
                sample.timetable.all().size() + " scheduled, " + sample.report.problems.size() + " unscheduled");

        String firstOk = sample.report.log.stream().filter(l -> l.startsWith("[OK]") || l.startsWith("[WARN]")).findFirst().orElse("");
        check("C03", "Fixed-time sessions are processed first and placed at their fixed time", "FR-19, FR-32, HC-08 / Scenario 7",
                firstOk.contains("SENG301-T → WED 13:00-16:00") && firstOk.contains("(fixed by request)"), firstOk);

        List<String> ownChecker = new ArrayList<>();
        ConstraintChecker checker = new ConstraintChecker(sample.store, sample.timetable);
        for (Assignment a : sample.timetable.all()) {
            List<Violation> v = checker.checkHard(a.session, a.slot, a.room, a);
            if (!v.isEmpty()) ownChecker.add(a.session.id() + " " + v);
        }
        check("C04", "No scheduled assignment violates a hard constraint (project checker)", "NFR-05, FR-22, HC-01..HC-09",
                ownChecker.isEmpty(), ownChecker.isEmpty() ? "0 violations in " + sample.timetable.all().size() + " assignments" : ownChecker.toString());

        List<String> independent = independentHardConstraintCheck(sample);
        check("C05", "No hard-constraint violation found by independent checks", "HC-01, HC-02, HC-03, HC-04, HC-05, HC-06, HC-07, HC-09 / Scenario 14",
                independent.isEmpty(), independent.isEmpty() ? "instructor, room and year-group overlaps, working hours, capacity, room type, availability: all OK" : independent.toString());

        Assignment lab201 = sample.timetable.find("SENG201-L"), t202 = sample.timetable.find("SENG202-T");
        check("C06", "Special requests are respected (mandatory room, preferred time)", "FR-31, FR-33, MR-01, SC-02",
                lab201 != null && lab201.room.id.equals("B202") && t202 != null && t202.slot.toString().equals("TUE 09:00-12:00"),
                "SENG201-L room=" + (lab201 == null ? "-" : lab201.room.id) + ", SENG202-T slot=" + (t202 == null ? "-" : t202.slot));

        List<String> labBefore = new ArrayList<>();
        for (Course c : sample.store.courses.values()) {
            Assignment t = sample.timetable.find(c.code + "-T"), l = sample.timetable.find(c.code + "-L");
            boolean allowed = !sample.store.requestsFor(c.code, RequestType.LAB_BEFORE_THEORY).isEmpty();
            if (t != null && l != null && !allowed && startsBefore(l.slot, t.slot)) labBefore.add(c.code);
        }
        check("C07", "Laboratory blocks are placed after their theory blocks", "SC-01, FR-25 / Scenario 8",
                labBefore.isEmpty(), labBefore.isEmpty() ? "all labs after theory" : "lab before theory: " + labBefore);

        Run again = run(root.resolve("data"));
        check("C08", "Generation is deterministic for the same input", "FR-30",
                describe(sample.timetable).equals(describe(again.timetable)), "two runs produced identical timetables");

        boolean retried = sample.report.log.stream().anyMatch(l -> l.contains("rejected attempt"));
        check("C09", "Alternative time slots / rooms are tried after a conflict", "FR-23 / Scenario 9",
                retried, sample.report.log.stream().filter(l -> l.contains("rejected attempt")).findFirst().orElse("none"));

        // ---------------------------------------------------------------- manual modification
        TimetableEditor editor = new TimetableEditor(sample.store, sample.timetable);
        expectRejected("C10", "Manual change: instructor conflict rejected", "FR-45, FR-46, NFR-06, HC-01 / Scenario 2", sample, editor, "SENG201-T", DayOfWeek.WEDNESDAY, 13, "A101", "HC-01");
        expectRejected("C11", "Manual change: room conflict rejected", "FR-45, FR-46, NFR-06, HC-02 / Scenario 3", sample, editor, "SENG202-T", DayOfWeek.WEDNESDAY, 9, "A101", "HC-02");
        expectRejected("C12", "Manual change: year-group conflict rejected", "FR-45, FR-46, NFR-06, HC-03 / Scenario 4", sample, editor, "SENG202-T", DayOfWeek.MONDAY, 11, "A102", "HC-03");
        expectRejected("C13", "Manual change: room capacity rejected", "FR-45, HC-05 / Scenario 5", sample, editor, "SENG101-T", DayOfWeek.THURSDAY, 13, "A201", "HC-05");
        expectRejected("C14", "Manual change: room type rejected", "FR-45, HC-06", sample, editor, "SENG201-L", DayOfWeek.THURSDAY, 9, "A101", "HC-06");
        expectRejected("C15", "Manual change: instructor unavailability rejected", "FR-45, HC-07 / Scenario 6", sample, editor, "SENG201-T", DayOfWeek.FRIDAY, 9, "A101", "HC-07");
        expectRejected("C16", "Manual change: mandatory fixed time enforced", "FR-45, HC-08 / Scenario 7", sample, editor, "SENG301-T", DayOfWeek.THURSDAY, 9, "A201", "HC-08");
        expectRejected("C17", "Manual change: working hours enforced", "FR-45, HC-04", sample, editor, "SENG202-L", DayOfWeek.THURSDAY, 16, "B203", "HC-04");
        expectRejected("C18", "Manual change: room unavailability rejected", "FR-45, HC-09", sample, editor, "SENG302-L", DayOfWeek.FRIDAY, 9, "B202", "HC-09");

        Assignment lab202 = sample.timetable.find("SENG202-L");
        TimetableEditor.Validation soft = editor.validateChange(lab202, new TimeSlot(DayOfWeek.MONDAY, 14, 2), sample.store.rooms.get("B203"));
        check("C19", "Soft-constraint violation is accepted only with a warning", "FR-47, SC-01",
                soft.accepted() && soft.soft().stream().anyMatch(w -> w.startsWith("SC-01")) && soft.soft().stream().noneMatch(w -> w.startsWith("SC-03")),
                "hard=" + soft.hard() + " soft=" + soft.soft());
        TimetableEditor.Validation declined = editor.applyChange(lab202, new TimeSlot(DayOfWeek.MONDAY, 14, 2), sample.store.rooms.get("B203"), false);
        check("C20", "Declining a soft warning keeps the current assignment", "FR-47, NFR-06",
                sample.timetable.find("SENG202-L").slot.toString().equals("TUE 12:00-14:00"), "SENG202-L still " + sample.timetable.find("SENG202-L").slot + " (soft=" + declined.soft() + ")");

        TimetableEditor.Validation ok = editor.applyChange(lab202, new TimeSlot(DayOfWeek.THURSDAY, 9, 2), sample.store.rooms.get("B203"), true);
        Assignment moved = sample.timetable.find("SENG202-L");
        check("C21", "Valid manual change is applied", "FR-44 / Scenario 13",
                ok.accepted() && ok.soft().isEmpty() && moved.slot.toString().equals("THU 09:00-11:00") && moved.room.id.equals("B203"),
                "SENG202-L -> " + moved.slot + " " + moved.room.id);

        Assignment t302 = sample.timetable.find("SENG302-T");
        SchedulingProblem removed = editor.removeAssignment(t302, sample.report);
        boolean listed = sample.timetable.find("SENG302-T") == null && removed.type == ProblemType.REMOVED && sample.report.problems.contains(removed);
        TimetableEditor.Validation back = editor.assignUnscheduled(removed, new TimeSlot(DayOfWeek.TUESDAY, 15, 2), sample.store.rooms.get("A102"), true, sample.report);
        check("C22", "Assignment can be removed and an unscheduled session assigned manually", "FR-48, FR-49 / Scenario 13",
                listed && back.accepted() && sample.timetable.find("SENG302-T") != null && sample.report.problems.isEmpty(),
                "removed as " + removed.type + ", re-assigned to " + sample.timetable.find("SENG302-T").slot);

        // ---------------------------------------------------------------- output
        Path out = root.resolve("build/test-output/core");
        new TimetablePrinter(sample.store).save(sample.timetable, sample.report, out);
        String txt = Files.readString(out.resolve("timetable.txt"));
        List<String> csv = Files.readAllLines(out.resolve("timetable.csv"));
        check("C23", "Timetable is exported to TXT (weekly grid per year) and CSV", "FR-58, FR-59",
                txt.contains("WEEKLY TIMETABLE - YEAR 1") && txt.contains("WEEKLY TIMETABLE - YEAR 4") && txt.contains("Dr. Mehmet Kaya")
                        && csv.size() == 12 && csv.get(0).equals("session,courseTitle,year,instructor,day,start,end,room"),
                "timetable.txt " + txt.length() + " chars, timetable.csv " + csv.size() + " lines");

        // ---------------------------------------------------------------- scenario: capacity 90
        Run cap = run(scenario("capacity-90"));
        List<SchedulingProblem> noRoom = cap.report.byType(ProblemType.NO_ROOM);
        check("C24", "Insufficient capacity leaves the session unscheduled as NO_ROOM", "HC-05, FR-27, FR-38, FR-39 / Scenarios 5, 10",
                noRoom.size() == 2 && reason(cap, "SENG101-T").equals("HC-05: no classroom with capacity >= 90")
                        && reason(cap, "SENG101-L").equals("HC-05: no laboratory with capacity >= 90"),
                noRoom.stream().map(p -> p.session.id() + " " + p.type + " " + p.reason).toList().toString());

        SchedulingProblem p101 = noRoom.stream().filter(p -> p.session.id().equals("SENG101-T")).findFirst().orElseThrow();
        TimeSlot suggestion = cap.scheduler.suggestSlot(p101.session);
        String draft = new EmailDraftGenerator().generateDraft(p101, suggestion);
        Path mail = new EmailDraftGenerator().saveDraft(p101, draft, out);
        check("C25", "Classroom request email is generated and saved", "FR-50, FR-51, FR-52, FR-53, FR-54 / Scenario 11",
                draft.contains("Subject: Classroom Request – SENG101") && draft.contains("Course: SENG101 – Introduction to Software Engineering (Theory)")
                        && draft.contains("Number of Students: 90") && draft.contains("Required Room Type: Classroom")
                        && suggestion != null && draft.contains("Preferred Time: ") && Files.exists(mail),
                "suggested " + suggestion + ", saved " + root.relativize(mail));
        check("C26", "Suggested time keeps instructor and year group free", "FR-52, HC-01, HC-03, HC-07",
                suggestion != null && new ConstraintChecker(cap.store, cap.timetable).checkInstructorConflict(p101.session, suggestion, null) == null
                        && new ConstraintChecker(cap.store, cap.timetable).checkYearGroupConflict(p101.session, suggestion, null) == null
                        && new ConstraintChecker(cap.store, cap.timetable).checkInstructorAvailability(p101.session, suggestion) == null,
                "suggestion " + suggestion);

        // ---------------------------------------------------------------- scenario: fixed time conflicts with HC-07
        Run fixed = run(scenario("fixed-time-conflict"));
        check("C27", "Mandatory request conflicting with a hard constraint is reported, not forced", "FR-36, HC-07, HC-08 / Scenario 7",
                fixed.timetable.find("SENG301-T") == null && reason(fixed, "SENG301-T").startsWith("HC-07: mandatory fixed time FRI 13:00-16:00")
                        && fixed.report.problems.get(0).type == ProblemType.CONSTRAINT,
                "SENG301-T " + fixed.report.problems.get(0).type + " — " + reason(fixed, "SENG301-T"));

        // ---------------------------------------------------------------- scenario: invalid input
        Run bad = run(scenario("invalid-input"));
        List<String> w = bad.summary.warnings();
        check("C28", "Invalid records are skipped with file name, line number and reason", "FR-02, FR-07, FR-08, FR-11, NFR-01 / Scenario 12",
                w.contains("courses.csv, line 5: invalid value \"three\" for theory hours -> record skipped")
                        && w.contains("constraints.txt, line 7: course \"SENG999\" not found -> request ignored")
                        && bad.summary.courses() == 5,
                w.toString());

        // ---------------------------------------------------------------- scenario: missing file
        Run missing = run(scenario("missing-rooms-file"));
        check("C29", "A missing input file is reported and generation does not run", "FR-06, FR-18, NFR-01 / Scenario 12",
                missing.summary.errors().stream().anyMatch(e -> e.contains("rooms.csv") && e.contains("not found"))
                        && !missing.store.isReady() && missing.timetable.all().isEmpty(),
                missing.summary.errors().toString());

        // ---------------------------------------------------------------- bug fixes (version 7)
        SchedulingProblem p101L = noRoom.stream().filter(p -> p.session.id().equals("SENG101-L")).findFirst().orElseThrow();
        EmailDraftGenerator mailer = new EmailDraftGenerator();
        Path mailOut = root.resolve("build/test-output/core-mail");
        Path tMail = mailer.saveDraft(p101, mailer.generateDraft(p101, cap.scheduler.suggestSlot(p101.session)), mailOut);
        Path lMail = mailer.saveDraft(p101L, mailer.generateDraft(p101L, cap.scheduler.suggestSlot(p101L.session)), mailOut);
        check("C30", "Theory and lab classroom requests of one course are saved to separate files", "FR-54 / BUG-01",
                !tMail.equals(lMail) && Files.exists(tMail) && Files.exists(lMail)
                        && Files.readString(tMail).contains("(Theory)") && Files.readString(lMail).contains("(Laboratory)"),
                tMail.getFileName() + " and " + lMail.getFileName());

        TimeSlot sugT = cap.scheduler.suggestSlot(p101.session), sugL = cap.scheduler.suggestSlot(p101L.session);
        boolean labAfterTheory = sugT != null && sugL != null && (sugT.day().getValue() < sugL.day().getValue()
                || (sugT.day() == sugL.day() && sugT.endHour() <= sugL.startHour()));
        check("C31", "Suggested times for the theory and lab of one course do not overlap", "FR-52, HC-01, HC-03 / BUG-02",
                sugT != null && sugL != null && !overlap(sugT, sugL) && labAfterTheory,
                "SENG101-T " + sugT + ", SENG101-L " + sugL);

        Run headerless = run(scenario("headerless-csv"));
        check("C32", "CSV files without a header line keep their first record", "FR-01, FR-03 / BUG-03",
                headerless.summary.courses() == 6 && headerless.summary.rooms() == 6 && headerless.summary.warnings().isEmpty()
                        && headerless.store.courses.containsKey("SENG101") && headerless.store.rooms.containsKey("A101"),
                "courses=" + headerless.summary.courses() + " rooms=" + headerless.summary.rooms() + " warnings=" + headerless.summary.warnings());

        Run noInstructors = run(scenario("missing-instructors-file"));
        List<String> niw = noInstructors.summary.warnings();
        check("C33", "A missing instructors.txt is reported once as the root cause, not once per course", "FR-06, NFR-01 / BUG-04",
                noInstructors.summary.errors().stream().anyMatch(e -> e.contains("instructors.txt") && e.contains("not found"))
                        && niw.size() == 2 && niw.stream().noneMatch(x -> x.contains("instructor I0"))
                        && niw.get(0).startsWith("courses.csv: 6 course record(s) skipped because no instructors were loaded")
                        && niw.get(1).startsWith("constraints.txt: 5 request(s) ignored because no courses were loaded")
                        && !noInstructors.store.isReady(),
                noInstructors.summary.errors() + " " + niw);

        // ---------------------------------------------------------------- backtracking search (version 7)
        check("C34", "With no conflict the search keeps the greedy result (no backtracking needed)", "FR-30, FR-21",
                sample.report.greedyPlaced == 11 && sample.report.searchPlaced == 11 && sample.report.log.stream().noneMatch(l -> l.contains("backtracking;")),
                "greedy " + sample.report.greedyPlaced + ", search " + sample.report.searchPlaced + ", nodes " + sample.report.searchNodes);

        Run trap = run(scenario("greedy-trap"));
        List<String> trapHard = independentHardConstraintCheck(trap);
        check("C35", "Backtracking places a session that the greedy order cannot place", "FR-22, FR-23 / greedy-trap",
                trap.report.greedyPlaced == 1 && trap.timetable.all().size() == 2 && trap.report.problems.isEmpty() && trapHard.isEmpty()
                        && trap.timetable.find("NET101-T").slot.toString().equals("MON 10:00-14:00")
                        && trap.report.log.stream().anyMatch(l -> l.startsWith("[OK] ALG101-T") && l.contains("rearranged by backtracking")),
                "greedy alone " + trap.report.greedyPlaced + "/2, backtracking " + trap.timetable.all().size() + "/2: " + describe(trap.timetable));

        Run over = run(scenario("overbooked-day"));
        SchedulingProblem che = over.report.find("CHE101-T");
        check("C36", "When no complete timetable exists, the search proves it and explains the real conflict", "FR-27, FR-38, NFR-09 / overbooked-day",
                over.timetable.all().size() == 2 && over.report.searchComplete && che != null && che.type == ProblemType.CONSTRAINT
                        && che.reason.startsWith("HC-03: every possible time clashes with other sessions (year group 1: MAT101-T, PHY101-T)")
                        && che.details.stream().anyMatch(d -> d.startsWith("Backtracking checked every arrangement: no timetable places more than 2 of the 3"))
                        && independentHardConstraintCheck(over).isEmpty(),
                che == null ? "CHE101-T scheduled" : che.reason + " | " + che.details);

        // ---------------------------------------------------------------- root-cause explanations (version 7)
        SchedulingProblem fixedProblem = fixed.report.find("SENG301-T");
        SchedulingProblem capProblem = cap.report.find("SENG101-T");
        check("C37", "Unscheduled sessions carry a root cause and what would help", "FR-39, NFR-09",
                fixedProblem.details.stream().anyMatch(d -> d.startsWith("Root cause: constraints.txt requires SENG301-T at FRI 13:00-16:00 (MANDATORY), but instructors.txt marks Dr. Mehmet Kaya unavailable"))
                        && capProblem.details.stream().anyMatch(d -> d.contains("largest classroom in rooms.csv is A101 with 80 seats"))
                        && capProblem.details.stream().anyMatch(d -> d.startsWith("What would help:")),
                fixedProblem.details.get(0) + " | " + capProblem.details.get(0));

        // ---------------------------------------------------------------- alternative timetables (version 7)
        List<AlternativeTimetable> alts = sample.scheduler.alternatives();
        Run sampleAgain = run(root.resolve("data"));
        List<String> altProblems = new ArrayList<>();
        Set<String> times = new HashSet<>();
        times.add(timesOf(again.timetable.all()));
        for (AlternativeTimetable alt : alts) {
            Timetable t = new Timetable();
            alt.assignments.forEach(t::add);
            List<String> v = independentHardConstraintCheck(new Run(sample.store, sample.summary, t, sample.scheduler, sample.report));
            if (!v.isEmpty()) altProblems.add(v.toString());
            if (alt.assignments.size() != 11) altProblems.add("only " + alt.assignments.size() + " sessions");
            if (!times.add(timesOf(alt.assignments))) altProblems.add("duplicate");
            if (alt.differences.isEmpty()) altProblems.add("no difference listed");
        }
        boolean ranked = true;
        for (int i = 1; i < alts.size(); i++) ranked &= alts.get(i - 1).softScore() <= alts.get(i).softScore();
        List<String> altsAgain = sampleAgain.scheduler.alternatives().stream().map(a -> a.differences.toString()).toList();
        check("C38", "Alternative timetables are offered when they exist: valid, distinct, ranked, deterministic", "FR-23, FR-30, HC-01..HC-09",
                alts.size() == Scheduler.MAX_ALTERNATIVES && altProblems.isEmpty() && ranked
                        && alts.stream().map(a -> a.differences.toString()).toList().equals(altsAgain)
                        && sample.scheduler.alternativesSummary().startsWith("5 alternative timetables also satisfy every hard constraint"),
                alts.size() + " alternatives, soft scores " + alts.stream().map(AlternativeTimetable::softScore).toList()
                        + (altProblems.isEmpty() ? "" : " problems " + altProblems) + "; first: " + (alts.isEmpty() ? "-" : alts.get(0).differences));

        Run forced = run(scenario("forced-unique"));
        check("C39", "No alternative is shown when the timetable is forced", "FR-23 / forced-unique",
                forced.timetable.all().size() == 1 && forced.scheduler.alternatives().isEmpty()
                        && forced.scheduler.alternativesSummary().startsWith("No alternative: the search checked every arrangement"),
                forced.scheduler.alternativesSummary());

        String before = describe(sampleAgain.timetable);
        AlternativeTimetable chosen = sampleAgain.scheduler.alternatives().get(0);
        String chosenText = chosen.assignments.stream().map(a -> a.session.id() + "@" + a.slot + "@" + a.room.id).sorted().toList().toString();
        sampleAgain.scheduler.applyAlternative(chosen);
        boolean previousKept = sampleAgain.scheduler.alternatives().stream()
                .anyMatch(a -> a.assignments.stream().map(x -> x.session.id() + "@" + x.slot + "@" + x.room.id).sorted().toList().toString().equals(before));
        check("C40", "An alternative can be applied, and the previous timetable stays available to switch back", "FR-44, NFR-06",
                describe(sampleAgain.timetable).equals(chosenText) && previousKept && independentHardConstraintCheck(sampleAgain).isEmpty()
                        && sampleAgain.report.problems.isEmpty(),
                "applied " + chosen.differences + "; previous timetable in list: " + previousKept);

        Assignment l202 = sampleAgain.timetable.find("SENG202-L");
        List<Scheduler.Move> moves = sampleAgain.scheduler.validMoves(l202);
        ConstraintChecker moveChecker = new ConstraintChecker(sampleAgain.store, sampleAgain.timetable);
        boolean allValid = moves.stream().allMatch(m -> moveChecker.checkHard(l202.session, m.slot(), m.room(), l202).isEmpty());
        boolean sortedBySoft = true;
        for (int i = 1; i < moves.size(); i++) sortedBySoft &= moves.get(i - 1).softWarnings().size() <= moves.get(i).softWarnings().size();
        check("C41", "Valid moves for one session are listed, all within the hard constraints", "FR-23, FR-44",
                !moves.isEmpty() && allValid && sortedBySoft && moves.stream().noneMatch(m -> m.slot().equalsSlot(l202.slot) && m.room() == l202.room),
                moves.size() + " valid moves for SENG202-L, first: " + (moves.isEmpty() ? "-" : moves.get(0)));

        System.out.println("=== CoreTest result: " + passed + " passed, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    // ==================================================================== helpers

    private record Run(DataStore store, DataLoader.LoadSummary summary, Timetable timetable, Scheduler scheduler, SchedulingReport report) {}

    private static Run run(Path dataDir) {
        DataStore store = new DataStore();
        DataLoader.LoadSummary summary = new DataLoader().loadAll(dataDir, store);
        Timetable timetable = new Timetable();
        Scheduler scheduler = new Scheduler(store, timetable);
        SchedulingReport report = store.isReady() ? scheduler.generate() : new SchedulingReport();
        return new Run(store, summary, timetable, scheduler, report);
    }

    private static Path scenario(String name) { return root.resolve("tests/data/scenarios").resolve(name); }

    private static String reason(Run r, String sessionId) {
        SchedulingProblem p = r.report.find(sessionId);
        return p == null ? "(scheduled)" : p.reason;
    }

    private static void expectRejected(String id, String title, String refs, Run r, TimetableEditor editor,
                                       String session, DayOfWeek day, int hour, String roomId, String code) {
        Assignment a = r.timetable.find(session);
        String before = a.slot + " " + a.room.id;
        TimetableEditor.Validation v = editor.applyChange(a, new TimeSlot(day, hour, a.slot.duration()), r.store.rooms.get(roomId), true);
        Assignment after = r.timetable.find(session);
        check(id, title, refs, !v.accepted() && v.hard().stream().anyMatch(x -> x.code.equals(code)) && (after.slot + " " + after.room.id).equals(before),
                session + " -> " + day.name().substring(0, 3) + " " + hour + ":00 " + roomId + ": " + v.hard() + "; kept at " + before);
    }

    /** Hard constraints re-checked without using ConstraintChecker. */
    private static List<String> independentHardConstraintCheck(Run r) {
        List<String> problems = new ArrayList<>();
        List<Assignment> all = r.timetable.all();
        for (int i = 0; i < all.size(); i++) {
            Assignment a = all.get(i);
            Course c = a.session.course;
            if (a.slot.day().getValue() > 5 || a.slot.startHour() < 9 || a.slot.endHour() > 17) problems.add("HC-04 " + a.session.id());
            if (a.room.capacity < c.students) problems.add("HC-05 " + a.session.id());
            RoomType needed = a.session.type == SessionType.THEORY ? RoomType.CLASSROOM : c.labRoomType;
            if (a.room.type != needed) problems.add("HC-06 " + a.session.id());
            Instructor in = r.store.instructors.get(c.instructorId);
            for (TimeSlot u : in.unavailable) if (overlap(u, a.slot)) problems.add("HC-07 " + a.session.id());
            for (TimeSlot u : a.room.unavailable) if (overlap(u, a.slot)) problems.add("HC-09 " + a.session.id());
            for (int j = i + 1; j < all.size(); j++) {
                Assignment b = all.get(j);
                if (!overlap(a.slot, b.slot)) continue;
                if (c.instructorId.equals(b.session.course.instructorId)) problems.add("HC-01 " + a.session.id() + "/" + b.session.id());
                if (a.room.id.equals(b.room.id)) problems.add("HC-02 " + a.session.id() + "/" + b.session.id());
                if (c.year == b.session.course.year) problems.add("HC-03 " + a.session.id() + "/" + b.session.id());
            }
        }
        return problems;
    }

    private static String timesOf(List<Assignment> assignments) {
        return assignments.stream().map(a -> a.session.id() + "@" + a.slot).sorted().toList().toString();
    }

    private static boolean overlap(TimeSlot a, TimeSlot b) {
        return a.day() == b.day() && a.startHour() < b.endHour() && b.startHour() < a.endHour();
    }

    private static boolean startsBefore(TimeSlot a, TimeSlot b) {
        return a.day().getValue() < b.day().getValue() || (a.day() == b.day() && a.startHour() < b.startHour());
    }

    private static String describe(Timetable t) {
        return t.all().stream().map(a -> a.session.id() + "@" + a.slot + "@" + a.room.id).sorted().toList().toString();
    }

    private static void check(String id, String title, String refs, boolean ok, String detail) {
        if (ok) passed++; else failed++;
        System.out.printf("%s %s | %s | %s%n      -> %s%n", ok ? "PASS" : "FAIL", id, title, refs, detail.replace(root.toString(), ".").replaceAll("\\s+", " ").trim());
    }
}

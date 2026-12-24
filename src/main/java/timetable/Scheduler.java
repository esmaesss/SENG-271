package timetable;

import java.time.DayOfWeek;
import java.util.*;

/**
 * Automatic timetable generation with a backtracking search.
 *
 * <p>Sessions are taken in a fixed order: mandatory fixed-time sessions first, then the largest classes (they have the
 * fewest rooms that fit), then course code, theory before lab. For each session the (time, room) options are tried in
 * this order: fixed or preferred time first, times without soft warnings before times with warnings, the preferred room
 * first, then the smallest room that fits.
 *
 * <p>The search is a depth-first branch and bound over these options:
 * <ul>
 *   <li>its first branch is the classic greedy pass, so whenever greedy places everything the result is the same;</li>
 *   <li>when a session has no valid option it backtracks and moves earlier sessions instead of giving up;</li>
 *   <li>forward checking: after every placement each later session must still have a valid option, otherwise the
 *       branch is cut early;</li>
 *   <li>when no complete timetable exists it keeps the arrangement that places the most sessions, and it can prove
 *       that no arrangement places more;</li>
 *   <li>a node limit keeps generation fast and deterministic (the same input always gives the same timetable).</li>
 * </ul>
 * After the main search, a second search looks for other timetables that satisfy every hard constraint and ranks them
 * by their soft-constraint warnings (see {@link #alternatives()}).
 */
final class Scheduler {
    /** Search nodes (option placements) for the main search. */
    static final int NODE_LIMIT = 200_000;
    /** Search nodes per pass of the alternative search, and the number of shuffled passes (fixed seeds, so still deterministic). */
    static final int ALTERNATIVE_NODE_LIMIT = 10_000, SHUFFLED_PASSES = 4;
    static final int MAX_ALTERNATIVES = 5;

    /** One valid way to move a scheduled session, with the soft warnings it would cause. */
    record Move(TimeSlot slot, Room room, List<String> softWarnings) {
        @Override public String toString() {
            return slot + " · " + room.id + (softWarnings.isEmpty() ? " · no warnings" : " · " + String.join("; ", softWarnings));
        }
    }

    private record Option(TimeSlot slot, Room room) {}
    /** A time that passes every check that does not depend on other sessions, with the rooms that are free then. */
    private record StaticSlot(TimeSlot slot, List<Room> rooms) {}
    private record Leaf(List<Assignment> assignments, int unplaced) {}

    private final DataStore store;
    private final Timetable timetable;
    private final ConstraintChecker checker;
    private final SchedulingReport report = new SchedulingReport();
    private final List<AlternativeTimetable> alternatives = new ArrayList<>();
    private String alternativesSummary = "Generate a timetable first.";

    // Prepared once per generation.
    private final Map<Session, List<Room>> suitableRooms = new HashMap<>();
    private final Map<Session, List<StaticSlot>> staticSlots = new HashMap<>();
    private List<Session> searchOrder = List.of();
    private List<Assignment> best = List.of();

    // Search state.
    private final LinkedHashMap<Session, Assignment> placed = new LinkedHashMap<>();
    private final Map<String, int[][]> instructorBusy = new HashMap<>(), roomBusy = new HashMap<>();
    private final int[][][] yearBusy = new int[5][6][17];
    private long nodes, nodeLimit;
    private boolean stopped, collecting;
    private int bestUnplaced, target, collectedThisPass, collectCap;
    /** During an alternative pass: this session may not use this time (forces a real change). */
    private Session avoidSession;
    private TimeSlot avoidSlot;
    private Map<Session, Assignment> greedyLeaf;
    private Random shuffle;
    private final List<Leaf> collected = new ArrayList<>();
    private final Set<String> seenTimes = new HashSet<>();

    Scheduler(DataStore store, Timetable timetable) {
        this.store = store;
        this.timetable = timetable;
        this.checker = new ConstraintChecker(store, timetable);
    }

    SchedulingReport generate() {
        timetable.clear();
        report.clear();
        alternatives.clear();
        suitableRooms.clear();
        staticSlots.clear();
        best = List.of();
        searchOrder = List.of();
        if (!store.isReady()) {
            report.log.add("[FAIL] Data is incomplete. Load courses, instructors and rooms first.");
            alternativesSummary = "Generate a timetable first.";
            return report;
        }
        List<Session> sessions = store.buildSessions();
        List<Session> order = processingOrder(sessions);

        // 1. Sessions that can never be placed (no room fits, or no time fits even in an empty timetable) are explained
        //    now and left out of the search.
        Map<Session, SchedulingProblem> problems = new HashMap<>();
        List<Session> searchable = new ArrayList<>();
        for (Session s : order) {
            SchedulingProblem p = prepare(s);
            if (p != null) problems.put(s, p);
            else searchable.add(s);
        }
        searchOrder = searchable;

        // 2. Backtracking search for the arrangement that places the most sessions.
        resetSearchState();
        nodes = 0;
        nodeLimit = NODE_LIMIT;
        stopped = false;
        collecting = false;
        shuffle = null;
        bestUnplaced = Integer.MAX_VALUE;
        greedyLeaf = null;
        dfs(0, 0);
        report.searchableSessions = searchable.size();
        report.searchPlaced = best.size();
        report.greedyPlaced = greedyLeaf == null ? 0 : greedyLeaf.size();
        report.searchNodes = nodes;
        report.searchComplete = !stopped;

        // 3. Explain every arrangeable session that is still unplaced, against the final timetable.
        install(best);
        Set<Session> placedSet = sessionsOf(best);
        for (Session s : searchable) if (!placedSet.contains(s)) problems.put(s, explainBlocked(s));

        // 4. Activity log in processing order, with soft warnings as they appear.
        replayLog(order, problems);
        report.warnings.addAll(store.warnings);
        addSearchSummary(sessions.size() - searchable.size());

        // 5. Other valid timetables.
        findAlternatives();
        report.log.add("[ALT] " + alternativesSummary);
        report.log.add("Summary: " + sessions.size() + " total · " + timetable.all().size() + " scheduled · "
                + report.problems.size() + " unscheduled · " + report.warnings.size() + " warnings");
        return report;
    }

    // ==================================================================== preparation

    private List<Session> processingOrder(List<Session> sessions) {
        List<Session> fixed = new ArrayList<>(), remaining = new ArrayList<>();
        for (Session s : sessions) {
            SpecialRequest r = checker.fixedRequest(s);
            if (r != null && r.mandatory()) fixed.add(s);
            else remaining.add(s);
        }
        fixed.sort(Comparator.comparing(Session::id));
        remaining.sort(Comparator.comparingInt((Session x) -> x.course.students).reversed()
                .thenComparing(x -> x.course.code)
                .thenComparingInt(x -> x.type == SessionType.THEORY ? 0 : 1));
        List<Session> order = new ArrayList<>(fixed);
        order.addAll(remaining);
        return order;
    }

    /** Computes the rooms and times that can ever work for the session; returns a problem when there are none. */
    private SchedulingProblem prepare(Session s) {
        SpecialRequest roomReq = checker.roomRequest(s);
        boolean mandatoryRoom = roomReq != null && roomReq.mandatory();
        List<Room> suitable = new ArrayList<>(store.rooms.values().stream().filter(r -> r.isSuitableFor(s))
                .sorted(Comparator.comparingInt(r -> r.capacity)).toList());
        if (mandatoryRoom) suitable.removeIf(r -> !r.id.equalsIgnoreCase(roomReq.value));
        if (suitable.isEmpty()) return noSuitableRoom(s, roomReq);
        if (roomReq != null && !mandatoryRoom)
            suitable.sort(Comparator.comparing((Room r) -> !r.id.equalsIgnoreCase(roomReq.value)).thenComparingInt(r -> r.capacity));
        suitableRooms.put(s, suitable);

        List<TimeSlot> base = baseCandidates(s);
        List<StaticSlot> slots = new ArrayList<>();
        for (TimeSlot t : base) {
            if (checker.checkWorkingHours(t) != null || checker.checkFixedTime(s, t) != null
                    || checker.checkInstructorAvailability(s, t) != null) continue;
            List<Room> free = suitable.stream().filter(r -> !r.isUnavailable(t)).toList();
            if (!free.isEmpty()) slots.add(new StaticSlot(t, free));
        }
        staticSlots.put(s, slots);
        return slots.isEmpty() ? explainImpossible(s, base, suitable) : null;
    }

    /** Fixed or preferred time first; a mandatory fixed time is the only candidate. */
    private List<TimeSlot> baseCandidates(Session s) {
        SpecialRequest req = checker.fixedRequest(s);
        List<TimeSlot> result = new ArrayList<>();
        if (req != null) {
            try {
                TimeSlot preferred = TimeSlot.parse(req.value);
                if (preferred.duration() != s.duration)
                    report.warnings.add("HC-08: " + s.id() + " fixed-time duration differs from session duration");
                result.add(new TimeSlot(preferred.day(), preferred.startHour(), s.duration));
            } catch (Exception e) {
                report.warnings.add("HC-08: invalid fixed time for " + s.id() + " — " + req.value);
            }
        }
        if (req == null || !req.mandatory()) {
            for (DayOfWeek day : WEEK) for (int h = 9; h + s.duration <= 17; h++) {
                TimeSlot t = new TimeSlot(day, h, s.duration);
                if (result.stream().noneMatch(x -> x.equalsSlot(t))) result.add(t);
            }
        }
        return result;
    }

    // ==================================================================== backtracking search

    private void dfs(int i, int unplaced) {
        if (stopped) return;
        if (collecting ? unplaced > target : unplaced >= bestUnplaced) return;
        if (i == searchOrder.size()) {
            leaf(unplaced);
            return;
        }
        // Forward checking: sessions from i on that already have no valid option will stay unplaced.
        int forced = 0;
        for (int j = i; j < searchOrder.size(); j++) if (!hasOption(searchOrder.get(j))) forced++;
        if (collecting ? unplaced + forced > target : unplaced + forced >= bestUnplaced) return;

        Session s = searchOrder.get(i);
        for (Option o : options(s)) {
            if (++nodes > nodeLimit) {
                stopped = true;
                return;
            }
            place(s, o);
            dfs(i + 1, unplaced);
            unplace(s);
            if (stopped || (!collecting && bestUnplaced == 0)) return;
        }
        dfs(i + 1, unplaced + 1); // leave this session unplaced
    }

    private void leaf(int unplaced) {
        if (!collecting) {
            bestUnplaced = unplaced;
            best = new ArrayList<>(placed.values());
            if (greedyLeaf == null) greedyLeaf = new HashMap<>(placed);
            return;
        }
        if (seenTimes.add(timeSignature(placed.values()))) {
            collected.add(new Leaf(new ArrayList<>(placed.values()), unplaced));
            if (++collectedThisPass >= collectCap) stopped = true;
        }
    }

    /** Valid options in the current state, in the order described in the class comment (shuffled in later alternative passes). */
    private List<Option> options(Session s) {
        List<StaticSlot> all = staticSlots.get(s);
        List<StaticSlot> ordered;
        if (shuffle != null) ordered = all;
        else {
            List<StaticSlot> clean = new ArrayList<>(), soft = new ArrayList<>();
            for (StaticSlot ss : all) (checker.checkSoft(s, ss.slot()).isEmpty() ? clean : soft).add(ss);
            clean.addAll(soft);
            ordered = clean;
        }
        List<Option> out = new ArrayList<>();
        for (StaticSlot ss : ordered) {
            if (s == avoidSession && ss.slot().equalsSlot(avoidSlot)) continue;
            if (!instructorFree(s, ss.slot()) || !yearFree(s, ss.slot())) continue;
            for (Room r : ss.rooms()) if (roomFree(r, ss.slot())) out.add(new Option(ss.slot(), r));
        }
        if (shuffle != null) Collections.shuffle(out, shuffle);
        return out;
    }

    private boolean hasOption(Session s) {
        if (placed.containsKey(s)) return true;
        for (StaticSlot ss : staticSlots.get(s)) {
            if (!instructorFree(s, ss.slot()) || !yearFree(s, ss.slot())) continue;
            for (Room r : ss.rooms()) if (roomFree(r, ss.slot())) return true;
        }
        return false;
    }

    private void place(Session s, Option o) {
        Assignment a = new Assignment(s, o.slot(), o.room());
        timetable.add(a);
        placed.put(s, a);
        mark(a, 1);
    }

    private void unplace(Session s) {
        Assignment a = placed.remove(s);
        timetable.remove(a);
        mark(a, -1);
    }

    private void mark(Assignment a, int delta) {
        int d = a.slot.day().getValue();
        int[][] in = instructorBusy.computeIfAbsent(a.session.course.instructorId, k -> new int[6][17]);
        int[][] room = roomBusy.computeIfAbsent(a.room.id, k -> new int[6][17]);
        for (int h = a.slot.startHour(); h < a.slot.endHour(); h++) {
            in[d][h] += delta;
            room[d][h] += delta;
            yearBusy[a.session.course.year][d][h] += delta;
        }
    }

    private boolean instructorFree(Session s, TimeSlot t) { return free(instructorBusy.get(s.course.instructorId), t); }

    private boolean yearFree(Session s, TimeSlot t) { return free(yearBusy[s.course.year], t); }

    private boolean roomFree(Room r, TimeSlot t) { return free(roomBusy.get(r.id), t); }

    private static boolean free(int[][] busy, TimeSlot t) {
        if (busy == null) return true;
        for (int h = t.startHour(); h < t.endHour(); h++) if (busy[t.day().getValue()][h] > 0) return false;
        return true;
    }

    private void resetSearchState() {
        timetable.clear();
        placed.clear();
        instructorBusy.clear();
        roomBusy.clear();
        for (int[][] y : yearBusy) for (int[] d : y) Arrays.fill(d, 0);
    }

    private void install(List<Assignment> assignments) {
        resetSearchState();
        for (Assignment a : assignments) timetable.add(a);
    }

    private static Set<Session> sessionsOf(Collection<Assignment> assignments) {
        Set<Session> set = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Assignment a : assignments) set.add(a.session);
        return set;
    }

    /** Session times only (rooms left out): two timetables that differ only in rooms count as the same. */
    private static String timeSignature(Collection<Assignment> assignments) {
        return assignments.stream().map(a -> a.session.id() + "@" + a.slot).sorted().toList().toString();
    }

    // ==================================================================== alternatives

    private void findAlternatives() {
        collected.clear();
        seenTimes.clear();
        if (searchOrder.isEmpty()) {
            alternativesSummary = "No alternative: there are no sessions that can be arranged.";
            install(best);
            return;
        }
        seenTimes.add(timeSignature(best));
        // Pass 0: normal order, one timetable. If it ends without finding any, the search was exhaustive: none exists.
        alternativePass(null, null, null, 1);
        boolean provenNone = !stopped && collected.isEmpty();
        if (!provenNone) {
            // One pass per session that must leave its current time: alternatives with good soft scores that each
            // change a different part of the week.
            for (Assignment a : best) alternativePass(a.session, a.slot, null, 1);
            for (int pass = 1; pass <= SHUFFLED_PASSES; pass++) alternativePass(null, null, new Random(271L * pass), 3);
        }
        collecting = false;
        avoidSession = null;
        avoidSlot = null;
        shuffle = null;
        install(best);

        List<Leaf> ranked = new ArrayList<>(collected);
        List<AlternativeTimetable> built = new ArrayList<>();
        Map<AlternativeTimetable, Integer> unplacedOf = new IdentityHashMap<>();
        for (Leaf leaf : ranked) {
            AlternativeTimetable alt = new AlternativeTimetable(leaf.assignments(), softWarningsOf(leaf.assignments()));
            unplacedOf.put(alt, leaf.unplaced());
            built.add(alt);
        }
        // Pick one at a time: most sessions placed, then fewest soft warnings, then the one that differs most from the
        // current timetable and the alternatives already picked (so the list is not five copies of one small change),
        // then discovery order. Every step is deterministic.
        List<List<Assignment>> picked = new ArrayList<>();
        picked.add(best);
        while (alternatives.size() < MAX_ALTERNATIVES && !built.isEmpty()) {
            AlternativeTimetable choice = null;
            int choiceDistance = -1;
            for (AlternativeTimetable alt : built) {
                int distance = Integer.MAX_VALUE;
                for (List<Assignment> other : picked) distance = Math.min(distance, timeDistance(alt.assignments, other));
                if (choice == null || unplacedOf.get(alt) < unplacedOf.get(choice)
                        || (unplacedOf.get(alt).equals(unplacedOf.get(choice)) && (alt.softScore() < choice.softScore()
                        || (alt.softScore() == choice.softScore() && distance > choiceDistance)))) {
                    choice = alt;
                    choiceDistance = distance;
                }
            }
            built.remove(choice);
            choice.compareWith(best);
            alternatives.add(choice);
            picked.add(choice.assignments);
        }

        int currentScore = softWarningsOf(best).size();
        if (!alternatives.isEmpty()) {
            AlternativeTimetable top = alternatives.get(0);
            boolean more = unplacedOf.get(top) < bestUnplaced;
            alternativesSummary = alternatives.size() + " alternative timetable" + (alternatives.size() == 1 ? "" : "s")
                    + " also satisfy every hard constraint" + (bestUnplaced > 0 && !more ? " (each places " + best.size() + " sessions as well)" : "")
                    + ". Best one: " + top.softScore() + " soft warning" + (top.softScore() == 1 ? "" : "s")
                    + ", current: " + currentScore + "." + (more ? " It places more sessions than the current timetable." : "");
        } else if (provenNone) {
            alternativesSummary = "No alternative: the search checked every arrangement and no other choice of times satisfies every hard constraint.";
        } else {
            alternativesSummary = "No alternative timetable found within the search limit.";
        }
    }

    private void alternativePass(Session avoid, TimeSlot avoidTime, Random random, int cap) {
        resetSearchState();
        nodes = 0;
        nodeLimit = ALTERNATIVE_NODE_LIMIT;
        stopped = false;
        collecting = true;
        target = bestUnplaced;
        collectedThisPass = 0;
        collectCap = cap;
        avoidSession = avoid;
        avoidSlot = avoidTime;
        shuffle = random;
        dfs(0, 0);
    }

    /** Number of sessions whose time differs between two timetables (a session placed in only one of them counts too). */
    private static int timeDistance(List<Assignment> a, List<Assignment> b) {
        Map<String, String> times = new HashMap<>();
        for (Assignment x : a) times.put(x.session.id(), x.slot.toString());
        int distance = 0;
        Set<String> seen = new HashSet<>();
        for (Assignment y : b) {
            seen.add(y.session.id());
            if (!y.slot.toString().equals(times.get(y.session.id()))) distance++;
        }
        for (String id : times.keySet()) if (!seen.contains(id)) distance++;
        return distance;
    }

    private List<String> softWarningsOf(List<Assignment> assignments) {
        Timetable t = new Timetable();
        assignments.forEach(t::add);
        return new ConstraintChecker(store, t).timetableSoftWarnings();
    }

    /** Alternatives ranked by soft score (best first); empty when the current timetable is the only valid one. */
    List<AlternativeTimetable> alternatives() { return Collections.unmodifiableList(alternatives); }

    /** One sentence on whether alternatives exist and how good they are. */
    String alternativesSummary() { return alternativesSummary; }

    /**
     * Replaces the timetable with the alternative. The timetable that was shown takes the alternative's place in the
     * list, so the coordinator can switch back. Problems and soft warnings are recalculated.
     */
    void applyAlternative(AlternativeTimetable alt) {
        int index = alternatives.indexOf(alt);
        if (index < 0) throw new IllegalArgumentException("Unknown alternative");
        List<Assignment> previous = new ArrayList<>(timetable.all());
        alternatives.set(index, new AlternativeTimetable(previous, softWarningsOf(previous)));
        install(alt.assignments);
        best = new ArrayList<>(alt.assignments);
        Set<Session> nowPlaced = sessionsOf(alt.assignments);
        Set<Session> searchable = Collections.newSetFromMap(new IdentityHashMap<>());
        searchable.addAll(searchOrder);
        report.problems.removeIf(p -> p.type == ProblemType.REMOVED || nowPlaced.contains(p.session) || searchable.contains(p.session));
        for (Session s : searchOrder) if (!nowPlaced.contains(s)) report.addProblem(explainBlocked(s));
        report.warnings.clear();
        report.warnings.addAll(alt.softWarnings);
        report.warnings.addAll(store.warnings);
        for (AlternativeTimetable a : alternatives) a.compareWith(timetable.all());
        report.log.add("[ALT] Applied an alternative timetable with " + alt.softScore() + " soft warning(s); the previous timetable is kept in the list.");
    }

    /** Every other (time, room) the session could move to without breaking a hard constraint, fewest soft warnings first. */
    List<Move> validMoves(Assignment a) {
        List<Move> moves = new ArrayList<>();
        for (DayOfWeek d : WEEK) for (int h = 9; h + a.session.duration <= 17; h++) {
            TimeSlot t = new TimeSlot(d, h, a.session.duration);
            for (Room r : store.rooms.values()) {
                if (t.equalsSlot(a.slot) && r == a.room) continue;
                if (checker.checkHard(a.session, t, r, a).isEmpty()) moves.add(new Move(t, r, checker.checkSoft(a.session, t, a)));
            }
        }
        moves.sort(Comparator.comparingInt(m -> m.softWarnings().size()));
        return moves;
    }

    // ==================================================================== explanations

    /** No room has the right type and capacity (or the mandatory room is not suitable). */
    private SchedulingProblem noSuitableRoom(Session s, SpecialRequest roomReq) {
        String type = s.requiredRoomType.name().toLowerCase(Locale.ROOT);
        String need = type + " with capacity >= " + s.course.students;
        List<String> details = new ArrayList<>();
        if (roomReq != null && roomReq.mandatory()) {
            Room r = store.rooms.get(roomReq.value);
            details.add("Root cause: constraints.txt requires room " + roomReq.value + " (MANDATORY), but "
                    + (r == null ? "that room is not in rooms.csv." : roomReq.value + " is a " + r.type.name().toLowerCase(Locale.ROOT)
                    + " with " + r.capacity + " seats and the session needs a " + need + "."));
            details.add("What would help: request a suitable room in constraints.txt, or make the request PREFERRED.");
            return new SchedulingProblem(s, ProblemType.NO_ROOM, "MR-01/HC-05/HC-06: mandatory room " + roomReq.value + " is not a " + need, details);
        }
        Optional<Room> largest = store.rooms.values().stream().filter(r -> r.type == s.requiredRoomType).max(Comparator.comparingInt(r -> r.capacity));
        if (largest.isPresent()) {
            details.add("Root cause: the largest " + type + " in rooms.csv is " + largest.get().id + " with " + largest.get().capacity
                    + " seats, but " + s.course.code + " has " + s.course.students + " students.");
            details.add("What would help: a " + type + " with at least " + s.course.students + " seats (send a classroom request), or split the group.");
            return new SchedulingProblem(s, ProblemType.NO_ROOM, "HC-05: no " + need, details);
        }
        details.add("Root cause: rooms.csv has no room of type " + s.requiredRoomType + ".");
        details.add("What would help: add a " + type + " to rooms.csv or send a classroom request.");
        return new SchedulingProblem(s, ProblemType.NO_ROOM, "HC-06: no " + need, details);
    }

    /** No time works even in an empty timetable: the cause is in the input data, not in the other sessions. */
    private SchedulingProblem explainImpossible(Session s, List<TimeSlot> base, List<Room> rooms) {
        SpecialRequest fixed = checker.fixedRequest(s);
        Instructor in = store.instructors.get(s.course.instructorId);
        String instructorName = in == null ? s.course.instructorId : in.name;
        String unavailable = in == null || in.unavailable.isEmpty() ? "-" : String.join("; ", in.unavailable.stream().map(TimeSlot::toString).distinct().toList());
        List<String> details = new ArrayList<>();
        if (base.isEmpty()) {
            details.add("Root cause: the mandatory fixed time in constraints.txt cannot be read.");
            return new SchedulingProblem(s, ProblemType.CONSTRAINT,
                    "HC-08: mandatory fixed time is invalid" + (fixed == null ? "" : " — " + fixed.value), details);
        }
        if (fixed != null && fixed.mandatory()) {
            TimeSlot t = base.get(0);
            Violation v = checker.checkWorkingHours(t);
            if (v == null) v = checker.checkInstructorAvailability(s, t);
            if (v != null) {
                details.add("Root cause: constraints.txt requires " + s.id() + " at " + t + " (MANDATORY), but "
                        + (v.code.equals("HC-07") ? "instructors.txt marks " + instructorName + " unavailable then (unavailable: " + unavailable + ")." : v.message + "."));
                details.add("What would help: change the fixed time or the instructor's availability. The session is not moved"
                        + " to another time because the request is mandatory.");
                return new SchedulingProblem(s, ProblemType.CONSTRAINT, v.code + ": mandatory fixed time " + t + " — " + v.message, details);
            }
            details.add("Root cause: every suitable room is unavailable at the mandatory fixed time: " + roomAvailability(rooms) + ".");
            details.add("What would help: change the fixed time, the room availability in rooms.csv, or send a classroom request.");
            return new SchedulingProblem(s, ProblemType.NO_ROOM, "HC-09: every suitable room is unavailable at the mandatory fixed time " + t, details);
        }
        int instructorBlocked = 0, roomBlocked = 0;
        for (TimeSlot t : base) {
            if (checker.checkInstructorAvailability(s, t) != null) instructorBlocked++;
            else roomBlocked++;
        }
        if (roomBlocked == 0) {
            details.add("Root cause: instructors.txt marks " + instructorName + " unavailable at every " + s.duration
                    + "-hour block of the week (unavailable: " + unavailable + ").");
            details.add("What would help: give the instructor at least one free " + s.duration + "-hour block, or assign another instructor.");
            return new SchedulingProblem(s, ProblemType.CONSTRAINT,
                    "HC-07: instructor " + instructorName + " is unavailable at every possible time for a " + s.duration + " h block", details);
        }
        if (instructorBlocked == 0) {
            details.add("Root cause: every suitable room is unavailable whenever it would be needed: " + roomAvailability(rooms) + ".");
            details.add("What would help: change the room availability in rooms.csv or send a classroom request.");
            return new SchedulingProblem(s, ProblemType.NO_ROOM, "HC-09: every suitable room is unavailable at every possible time", details);
        }
        details.add("Root cause: even in an empty timetable no time works: the instructor is unavailable at " + instructorBlocked
                + " candidate time(s) and every suitable room is unavailable at the other " + roomBlocked + ".");
        details.add("Instructor " + instructorName + " unavailable: " + unavailable + "; rooms: " + roomAvailability(rooms) + ".");
        return new SchedulingProblem(s, ProblemType.CONSTRAINT,
                "HC-07/HC-09: no time works even in an empty timetable (instructor unavailable or all suitable rooms unavailable)", details);
    }

    private static String roomAvailability(List<Room> rooms) {
        return String.join(", ", rooms.stream().map(r -> r.id + " unavailable "
                + (r.unavailable.isEmpty() ? "never" : String.join("; ", r.unavailable.stream().map(TimeSlot::toString).distinct().toList()))).toList());
    }

    /**
     * The session fits in an empty timetable but not in the final one: lists which sessions take each possible time,
     * so the coordinator sees the real conflict, and says whether the search proved that no arrangement does better.
     */
    private SchedulingProblem explainBlocked(Session s) {
        List<StaticSlot> slots = staticSlots.get(s);
        Set<String> yearBy = new TreeSet<>(), instructorBy = new TreeSet<>(), roomBy = new TreeSet<>();
        int yearCount = 0, instructorCount = 0, roomOnly = 0;
        Violation firstSlotViolation = null;
        for (StaticSlot ss : slots) {
            boolean y = false, i = false;
            for (Assignment a : timetable.all()) {
                if (!a.slot.overlaps(ss.slot())) continue;
                if (a.session.course.year == s.course.year) { y = true; yearBy.add(a.session.id()); }
                if (a.session.course.instructorId.equals(s.course.instructorId)) { i = true; instructorBy.add(a.session.id()); }
            }
            if (y) yearCount++;
            if (i) instructorCount++;
            if (firstSlotViolation == null && (i || y)) {
                firstSlotViolation = i ? checker.checkInstructorConflict(s, ss.slot(), null) : checker.checkYearGroupConflict(s, ss.slot(), null);
            }
            if (!y && !i) {
                roomOnly++;
                for (Room r : ss.rooms())
                    for (Assignment a : timetable.all())
                        if (a.room.id.equals(r.id) && a.slot.overlaps(ss.slot())) roomBy.add(a.session.id() + " in " + r.id);
            }
        }
        Instructor in = store.instructors.get(s.course.instructorId);
        String instructorName = in == null ? s.course.instructorId : in.name;
        SpecialRequest fixed = checker.fixedRequest(s), roomReq = checker.roomRequest(s);
        boolean fixedOnly = fixed != null && fixed.mandatory();
        ProblemType type = roomOnly > 0 ? ProblemType.NO_ROOM : ProblemType.CONSTRAINT;

        String reason;
        if (fixedOnly && roomOnly > 0) reason = "HC-02/HC-09: all suitable rooms are occupied or unavailable at the mandatory fixed time";
        else if (fixedOnly) reason = firstSlotViolation.code + ": mandatory fixed time " + slots.get(0).slot() + " — " + firstSlotViolation.message;
        else if (roomOnly > 0 && roomReq != null && roomReq.mandatory())
            reason = "MR-01: requested room " + roomReq.value + " is busy or unavailable in every valid time slot";
        else if (roomOnly > 0) reason = "HC-02/HC-09: all suitable rooms are occupied or unavailable";
        else {
            String codes = yearCount >= instructorCount ? (instructorCount > 0 ? "HC-03/HC-01" : "HC-03") : (yearCount > 0 ? "HC-01/HC-03" : "HC-01");
            List<String> who = new ArrayList<>();
            if (!yearBy.isEmpty()) who.add("year group " + s.course.year + ": " + shortList(yearBy));
            if (!instructorBy.isEmpty()) who.add("instructor " + instructorName + ": " + shortList(instructorBy));
            reason = codes + ": every possible time clashes with other sessions (" + String.join("; ", who) + ")";
        }

        List<String> details = new ArrayList<>();
        details.add("Root cause: " + s.id() + " fits in an empty timetable (" + slots.size() + " possible time"
                + (slots.size() == 1 ? "" : "s") + "), but other sessions take every one of them.");
        if (yearCount > 0) details.add("Year group " + s.course.year + " is busy at " + yearCount + " of them (" + String.join(", ", yearBy) + ").");
        if (instructorCount > 0) details.add("Instructor " + instructorName + " is busy at " + instructorCount + " of them (" + String.join(", ", instructorBy) + ").");
        if (roomOnly > 0) details.add("At the other " + roomOnly + ", every suitable room is taken (" + String.join(", ", roomBy) + ").");
        if (report.searchComplete) details.add("Backtracking checked every arrangement: no timetable places more than " + best.size()
                + " of the " + searchOrder.size() + " sessions that can be arranged, so moving other sessions cannot fix this.");
        else details.add("The search stopped at its limit of " + NODE_LIMIT + " nodes; this is the best arrangement it found.");
        details.add(roomOnly > 0 ? "What would help: a classroom request for this time, or another room of the right type."
                : "What would help: relax one of the constraints above, for example a fixed time or the instructor's availability.");
        return new SchedulingProblem(s, type, reason, details);
    }

    private static String shortList(Collection<String> items) {
        List<String> list = new ArrayList<>(items);
        return list.size() <= 4 ? String.join(", ", list) : String.join(", ", list.subList(0, 4)) + " and " + (list.size() - 4) + " more";
    }

    // ==================================================================== activity log

    /** Writes the log in processing order. Placed sessions are replayed one by one so the rejected-attempt counts match what the search saw. */
    private void replayLog(List<Session> order, Map<Session, SchedulingProblem> problems) {
        Map<Session, Assignment> chosen = new IdentityHashMap<>();
        for (Assignment a : best) chosen.put(a.session, a);
        timetable.clear();
        for (Session s : order) {
            SchedulingProblem p = problems.get(s);
            if (p != null) {
                report.addProblem(p);
                report.log.add("[FAIL] " + s.id() + " · " + p.type + " · " + p.reason);
                continue;
            }
            Assignment a = chosen.get(s);
            int attempts = rejectedBefore(s, a);
            timetable.add(a);
            List<String> soft = checker.checkSoft(s, a.slot);
            soft.forEach(w -> report.warnings.add(s.id() + " · " + w));
            SpecialRequest fixed = checker.fixedRequest(s), roomReq = checker.roomRequest(s);
            boolean fixedOnly = fixed != null && fixed.mandatory();
            String note = fixedOnly ? " (fixed by request)" : roomReq != null ? " (special request: room " + roomReq.value + ")" : "";
            if (attempts > 0) note += " (after " + attempts + " rejected attempt" + (attempts == 1 ? "" : "s") + ")";
            Assignment first = greedyLeaf == null ? null : greedyLeaf.get(s);
            if (first == null) note += " (placed by backtracking; the greedy order left no place for it)";
            else if (!first.slot.equalsSlot(a.slot) || first.room != a.room)
                note += " (rearranged by backtracking; greedy choice was " + first.slot + " · " + first.room.id + ")";
            report.log.add((soft.isEmpty() ? "[OK] " : "[WARN] ") + s.id() + " → " + a.slot + " · " + a.room.id + note
                    + (soft.isEmpty() ? "" : " · " + String.join("; ", soft)));
        }
    }

    /** Options tried before the chosen one that broke a hard constraint, counted like the original greedy pass. */
    private int rejectedBefore(Session s, Assignment chosen) {
        int warningsBefore = report.warnings.size();
        List<TimeSlot> base = baseCandidates(s);
        // baseCandidates already reported any HC-08 input problem during preparation; drop the repeated copy.
        while (report.warnings.size() > warningsBefore) report.warnings.remove(report.warnings.size() - 1);
        List<TimeSlot> clean = new ArrayList<>(), soft = new ArrayList<>();
        for (TimeSlot t : base) (checker.checkSoft(s, t).isEmpty() ? clean : soft).add(t);
        clean.addAll(soft);
        int attempts = 0;
        for (TimeSlot t : clean) {
            if (checker.checkWorkingHours(t) != null || checker.checkFixedTime(s, t) != null || checker.checkInstructorAvailability(s, t) != null
                    || checker.checkInstructorConflict(s, t, null) != null || checker.checkYearGroupConflict(s, t, null) != null) {
                attempts++;
                continue;
            }
            for (Room r : suitableRooms.get(s)) {
                if (t.equalsSlot(chosen.slot) && r == chosen.room) return attempts;
                if (checker.checkRoomAvailability(r, t) != null || checker.checkRoomConflict(s, r, t, null) != null) attempts++;
            }
        }
        return attempts;
    }

    private void addSearchSummary(int excluded) {
        int n = report.searchableSessions, placedCount = report.searchPlaced, greedy = report.greedyPlaced;
        if (n == 0) return;
        if (placedCount > greedy)
            report.log.add("[SEARCH] Backtracking placed " + placedCount + " of " + n + " arrangeable sessions; the greedy order alone would place "
                    + greedy + " (" + report.searchNodes + " search nodes).");
        else if (placedCount == n)
            report.log.add("[SEARCH] Every arrangeable session (" + n + " of " + n + ") was placed without backtracking (" + report.searchNodes + " search nodes).");
        if (placedCount < n) {
            if (report.searchComplete)
                report.log.add("[SEARCH] Exhaustive search: no timetable places more than " + placedCount + " of " + n
                        + " arrangeable sessions, so the unscheduled ones are real conflicts (" + report.searchNodes + " search nodes).");
            else
                report.log.add("[SEARCH] The search stopped at its limit of " + NODE_LIMIT + " nodes; the timetable is the best arrangement found.");
        }
        if (excluded > 0)
            report.log.add("[SEARCH] " + excluded + " session" + (excluded == 1 ? " was" : "s were")
                    + " left out of the search because no room or time can ever fit (reasons above).");
    }

    // ==================================================================== classroom request suggestions

    /**
     * Suggests a time for a classroom request: instructor available and free (HC-07, HC-01), year group free (HC-03) and
     * fixed time respected (HC-08). The suggestion is chosen together with the suggestions for every other session that
     * is still waiting for a room, so that, for example, the theory and the lab of the same course never get the same time.
     */
    TimeSlot suggestSlot(Session s) {
        List<Session> waiting = new ArrayList<>();
        for (SchedulingProblem p : report.byType(ProblemType.NO_ROOM)) waiting.add(p.session);
        if (!waiting.contains(s)) waiting.add(s);
        return suggestSlots(waiting).get(s.id());
    }

    /** Joint suggestions for several sessions (session id to time); a session with no possible time is left out. */
    Map<String, TimeSlot> suggestSlots(List<Session> sessions) {
        List<Session> order = new ArrayList<>(sessions);
        order.sort(Comparator.comparing((Session x) -> x.course.code).thenComparingInt(x -> x.type == SessionType.THEORY ? 0 : 1));
        LinkedHashMap<Session, TimeSlot> chosen = new LinkedHashMap<>();
        int[] budget = {20_000};
        if (!searchSuggestions(order, 0, chosen, budget)) {
            // No combination fits all of them: give each session the first time that still fits the earlier suggestions.
            chosen.clear();
            for (Session s : order) {
                List<TimeSlot> c = suggestionCandidates(s, chosen);
                if (!c.isEmpty()) chosen.put(s, c.get(0));
            }
        }
        Map<String, TimeSlot> result = new LinkedHashMap<>();
        chosen.forEach((session, slot) -> result.put(session.id(), slot));
        return result;
    }

    private boolean searchSuggestions(List<Session> order, int i, LinkedHashMap<Session, TimeSlot> chosen, int[] budget) {
        if (i == order.size()) return true;
        Session s = order.get(i);
        for (TimeSlot t : suggestionCandidates(s, chosen)) {
            if (--budget[0] < 0) return false;
            chosen.put(s, t);
            if (searchSuggestions(order, i + 1, chosen, budget)) return true;
            chosen.remove(s);
        }
        return false;
    }

    /** Valid suggestion times for one session, given the suggestions already chosen; times that keep the lab after its theory come first. */
    private List<TimeSlot> suggestionCandidates(Session s, Map<Session, TimeSlot> chosen) {
        List<TimeSlot> good = new ArrayList<>(), later = new ArrayList<>();
        for (DayOfWeek d : WEEK) for (int h = 9; h + s.duration <= 17; h++) {
            TimeSlot t = new TimeSlot(d, h, s.duration);
            if (checker.checkInstructorAvailability(s, t) != null || checker.checkInstructorConflict(s, t, null) != null
                    || checker.checkYearGroupConflict(s, t, null) != null || checker.checkFixedTime(s, t) != null) continue;
            boolean clash = false, keepsOrder = true;
            for (Map.Entry<Session, TimeSlot> e : chosen.entrySet()) {
                Session other = e.getKey();
                if (e.getValue().overlaps(t) && (other.course.year == s.course.year || other.course.instructorId.equals(s.course.instructorId))) clash = true;
                if (other.course == s.course && !labMayPrecede(s) && !inTheoryLabOrder(s, t, other, e.getValue())) keepsOrder = false;
            }
            Assignment sibling = timetable.find(s.course.code + (s.type == SessionType.THEORY ? "-L" : "-T"));
            if (sibling != null && !labMayPrecede(s) && !inTheoryLabOrder(s, t, sibling.session, sibling.slot)) keepsOrder = false;
            if (clash) continue;
            (keepsOrder ? good : later).add(t);
        }
        good.addAll(later);
        return good;
    }

    private boolean labMayPrecede(Session s) { return !store.requestsFor(s.course.code, RequestType.LAB_BEFORE_THEORY).isEmpty(); }

    /** True when the theory block of the course starts before its lab block. */
    private static boolean inTheoryLabOrder(Session s, TimeSlot t, Session other, TimeSlot otherSlot) {
        TimeSlot theory = s.type == SessionType.THEORY ? t : otherSlot, lab = s.type == SessionType.THEORY ? otherSlot : t;
        return theory.day().getValue() < lab.day().getValue() || (theory.day() == lab.day() && theory.endHour() <= lab.startHour());
    }

    private static final List<DayOfWeek> WEEK = List.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY);
    SchedulingReport report() { return report; }
}

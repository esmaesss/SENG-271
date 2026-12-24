package timetable;

import java.util.*;

final class SchedulingReport {
    final List<SchedulingProblem> problems = new ArrayList<>();
    final List<String> warnings = new ArrayList<>(), log = new ArrayList<>();
    /** Search statistics of the last generation (see Scheduler). */
    int searchableSessions, greedyPlaced, searchPlaced;
    long searchNodes;
    /** True when the search finished without reaching its node limit, so no timetable places more sessions. */
    boolean searchComplete;

    void clear() {
        problems.clear(); warnings.clear(); log.clear();
        searchableSessions = greedyPlaced = searchPlaced = 0; searchNodes = 0; searchComplete = false;
    }

    void addProblem(SchedulingProblem p) { problems.add(p); }

    List<SchedulingProblem> byType(ProblemType type) { return problems.stream().filter(p -> p.type == type).toList(); }

    int scheduledCount() { return log.stream().mapToInt(s -> s.startsWith("[OK]") || s.startsWith("[WARN]") ? 1 : 0).sum(); }

    SchedulingProblem find(String sessionId) {
        return problems.stream().filter(p -> p.session.id().equalsIgnoreCase(sessionId)).findFirst().orElse(null);
    }
}

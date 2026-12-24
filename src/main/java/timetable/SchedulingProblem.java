package timetable;

import java.util.*;

final class SchedulingProblem {
    final Session session;
    final ProblemType type;
    /** One line with the rule code, shown in tables and in the log. */
    final String reason;
    /** The root cause and the facts behind it, one line each: what blocked the session and what would unblock it. */
    final List<String> details;

    SchedulingProblem(Session session, ProblemType type, String reason) { this(session, type, reason, List.of()); }

    SchedulingProblem(Session session, ProblemType type, String reason, List<String> details) {
        this.session = session;
        this.type = type;
        this.reason = reason;
        this.details = List.copyOf(details);
    }

    /** The reason followed by the detail lines, for the "Why?" panel and exports. */
    String explanation() {
        StringBuilder b = new StringBuilder(session.id()).append(" · ").append(type).append('\n').append(reason).append('\n');
        for (String d : details) b.append("  • ").append(d).append('\n');
        return b.toString();
    }

    /** Shown in selection dialogs (e.g. classroom request), as in Screen 7 of the assignment. */
    @Override public String toString() {
        return session.id() + "  (Year " + session.course.year + ", " + session.course.students + " students, "
                + session.requiredRoomType + ", " + session.duration + " h)";
    }
}

package timetable;

import java.time.DayOfWeek;
import java.util.*;

final class SchedulingProblem {
    final Session session;
    final ProblemType type;
    final String reason;
    SchedulingProblem(Session session, ProblemType type, String reason) { this.session=session; this.type=type; this.reason=reason; }
    /** Shown in selection dialogs (e.g. classroom request), as in Screen 7 of the assignment. */
    @Override public String toString() {
        return session.id()+"  (Year "+session.course.year+", "+session.course.students+" students, "+session.requiredRoomType+", "+session.duration+" h)";
    }
}

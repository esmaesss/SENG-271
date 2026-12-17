package timetable;

import java.time.DayOfWeek;
import java.util.*;

final class TimetableEditor {
    record Validation(boolean accepted,List<Violation> hard,List<String> soft) {}
    private final DataStore store; private final Timetable timetable; private final ConstraintChecker checker;
    TimetableEditor(DataStore store,Timetable timetable) { this.store=store; this.timetable=timetable; checker=new ConstraintChecker(store,timetable); }
    Validation validateChange(Assignment current,TimeSlot proposed,Room room) {
        List<Violation> hard=checker.checkHard(current.session,proposed,room,current);
        List<String> soft=checker.checkSoft(current.session,proposed,current);
        return new Validation(hard.isEmpty(),hard,soft);
    }
    Validation applyChange(Assignment current,TimeSlot proposed,Room room,boolean acceptSoft) {
        Validation v=validateChange(current,proposed,room);
        if(!v.accepted()||(!v.soft().isEmpty()&&!acceptSoft)) return v;
        timetable.remove(current); timetable.add(new Assignment(current.session,proposed,room)); return v;
    }
    /** Removes the assignment and records the session as unscheduled (REMOVED) so it can be assigned again later. */
    SchedulingProblem removeAssignment(Assignment assignment,SchedulingReport report) {
        timetable.remove(assignment);
        SchedulingProblem p=new SchedulingProblem(assignment.session,ProblemType.REMOVED,"Removed manually by the coordinator (was "+assignment.slot+" · "+assignment.room.id+")");
        report.addProblem(p); return p;
    }
    /** Validates a manual assignment of an unscheduled session with the same hard checks as automatic scheduling. */
    Validation validateAssignment(Session session,TimeSlot slot,Room room) {
        List<Violation> hard=checker.checkHard(session,slot,room,null); List<String> soft=checker.checkSoft(session,slot);
        return new Validation(hard.isEmpty(),hard,soft);
    }
    Validation assignUnscheduled(SchedulingProblem problem,TimeSlot slot,Room room,boolean acceptSoft,SchedulingReport report) {
        Validation v=validateAssignment(problem.session,slot,room);
        if(!v.accepted()||(!v.soft().isEmpty()&&!acceptSoft)) return v;
        timetable.add(new Assignment(problem.session,slot,room)); report.problems.remove(problem); return v;
    }
}

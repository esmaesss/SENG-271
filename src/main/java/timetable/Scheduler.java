package timetable;

import java.time.DayOfWeek;
import java.util.*;

final class Scheduler {
    private final DataStore store; private final Timetable timetable; private final ConstraintChecker checker;
    private final SchedulingReport report=new SchedulingReport();
    Scheduler(DataStore store,Timetable timetable) { this.store=store; this.timetable=timetable; this.checker=new ConstraintChecker(store,timetable); }
    SchedulingReport generate() {
        timetable.clear(); report.clear();
        if(!store.isReady()) { report.log.add("[FAIL] Data is incomplete. Load courses, instructors and rooms first."); return report; }
        List<Session> sessions=store.buildSessions();
        List<Session> fixed=new ArrayList<>(), remaining=new ArrayList<>();
        for(Session s:sessions) { SpecialRequest r=checker.fixedRequest(s); if(r!=null&&r.mandatory()) fixed.add(s); else remaining.add(s); }
        fixed.sort(Comparator.comparing(x->x.id()));
        for(Session s:fixed) schedule(s,true);
        remaining.sort(Comparator.comparingInt((Session x)->x.course.students).reversed().thenComparing(x->x.course.code).thenComparingInt(x->x.type==SessionType.THEORY?0:1));
        for(Session s:remaining) schedule(s,false);
        report.warnings.addAll(store.warnings);
        report.log.add("Summary: "+sessions.size()+" total · "+timetable.all().size()+" scheduled · "+report.problems.size()+" unscheduled · "+report.warnings.size()+" warnings");
        return report;
    }
    private void schedule(Session s,boolean fixedOnly) {
        List<Room> suitable=store.rooms.values().stream().filter(r->r.isSuitableFor(s)).sorted(Comparator.comparingInt(r->r.capacity)).toList();
        SpecialRequest roomReq=checker.roomRequest(s);
        if(roomReq!=null&&roomReq.mandatory()) suitable=suitable.stream().filter(r->r.id.equalsIgnoreCase(roomReq.value)).toList();
        if(suitable.isEmpty()) {
            String need=s.requiredRoomType.name().toLowerCase(Locale.ROOT)+" with capacity >= "+s.course.students;
            if(roomReq!=null&&roomReq.mandatory()) fail(s,ProblemType.NO_ROOM,"MR-01/HC-05/HC-06: mandatory room "+roomReq.value+" is not a "+need);
            else fail(s,ProblemType.NO_ROOM,(store.rooms.values().stream().anyMatch(r->r.type==s.requiredRoomType)?"HC-05":"HC-06")+": no "+need);
            return;
        }
        List<TimeSlot> slots=candidates(s,fixedOnly);
        Map<String,Integer> rejected=new LinkedHashMap<>(); boolean slotPassed=false, roomBlocked=false; int attempts=0;
        Map<String,String> example=new HashMap<>(); // first message seen for each violated constraint code
        for(TimeSlot slot:slots) {
            List<Violation> slotViolations=new ArrayList<>();
            add(slotViolations,checker.checkWorkingHours(slot)); add(slotViolations,checker.checkFixedTime(s,slot));
            add(slotViolations,checker.checkInstructorAvailability(s,slot)); add(slotViolations,checker.checkInstructorConflict(s,slot,null));
            add(slotViolations,checker.checkYearGroupConflict(s,slot,null));
            if(!slotViolations.isEmpty()) { attempts++; slotViolations.forEach(v->{ rejected.merge(v.code,1,Integer::sum); example.putIfAbsent(v.code,v.message); }); continue; }
            slotPassed=true;
            List<Room> ordered=new ArrayList<>(suitable);
            if(roomReq!=null&&!roomReq.mandatory()) ordered.sort(Comparator.comparing((Room r)->!r.id.equalsIgnoreCase(roomReq.value)).thenComparingInt(r->r.capacity));
            for(Room room:ordered) {
                List<Violation> roomViolations=new ArrayList<>(); add(roomViolations,checker.checkRoomCapacity(s,room)); add(roomViolations,checker.checkRoomType(s,room));
                add(roomViolations,checker.checkRoomAvailability(room,slot)); add(roomViolations,checker.checkRoomConflict(s,room,slot,null));
                if(roomReq!=null&&roomReq.mandatory()&&!roomReq.value.equalsIgnoreCase(room.id)) add(roomViolations,new Violation("MR-01","Mandatory room is "+roomReq.value));
                if(roomViolations.isEmpty()) {
                    Assignment a=new Assignment(s,slot,room); timetable.add(a);
                    List<String> soft=checker.checkSoft(s,slot); soft.forEach(w->report.warnings.add(s.id()+" · "+w));
                    String note=fixedOnly?" (fixed by request)":roomReq!=null?" (special request: room "+roomReq.value+")":"";
                    if(attempts>0) note+=" (after "+attempts+" rejected attempt"+(attempts==1?"":"s")+")";
                    report.log.add((soft.isEmpty()?"[OK] ":"[WARN] ")+s.id()+" → "+slot+" · "+room.id+note+(soft.isEmpty()?"":" · "+String.join("; ",soft)));
                    return;
                }
                attempts++; roomBlocked=true; roomViolations.forEach(v->rejected.merge(v.code,1,Integer::sum));
            }
            if(fixedOnly) break;
        }
        if(slotPassed&&roomBlocked&&roomReq!=null&&roomReq.mandatory()) fail(s,ProblemType.NO_ROOM,"MR-01: requested room "+roomReq.value+" is busy or unavailable in every valid time slot");
        else if(slotPassed&&roomBlocked) fail(s,ProblemType.NO_ROOM,"HC-02/HC-09: all suitable rooms are occupied or unavailable"+(fixedOnly?" at the mandatory fixed time":""));
        else { String code=rejected.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("HC-08");
            String detail=example.getOrDefault(code,"");
            String reason=fixedOnly ? code+": mandatory fixed time "+(slots.isEmpty()?"is invalid":slots.get(0))+(detail.isEmpty()?"":" — "+detail)
                                    : code+": no valid time slot found"+(detail.isEmpty()?"":" (e.g. "+detail+")");
            fail(s,ProblemType.CONSTRAINT,reason); }
    }
    private void add(List<Violation> v,Violation x) { if(x!=null) v.add(x); }
    private List<TimeSlot> candidates(Session s,boolean fixedOnly) {
        SpecialRequest req=checker.fixedRequest(s); List<TimeSlot> result=new ArrayList<>();
        if(req!=null) { try { TimeSlot preferred=TimeSlot.parse(req.value); if(preferred.duration()!=s.duration) report.warnings.add("HC-08: "+s.id()+" fixed-time duration differs from session duration");
                result.add(new TimeSlot(preferred.day(),preferred.startHour(),s.duration)); } catch(Exception e) { report.warnings.add("HC-08: invalid fixed time for "+s.id()+" — "+req.value); }
        }
        if(!fixedOnly && (req==null || !req.mandatory())) for(DayOfWeek day:List.of(DayOfWeek.MONDAY,DayOfWeek.TUESDAY,DayOfWeek.WEDNESDAY,DayOfWeek.THURSDAY,DayOfWeek.FRIDAY))
            for(int h=9;h+s.duration<=17;h++) { TimeSlot t=new TimeSlot(day,h,s.duration); if(result.stream().noneMatch(x->x.equalsSlot(t))) result.add(t); }
        List<TimeSlot> clean=new ArrayList<>(), soft=new ArrayList<>();
        for(TimeSlot t:result) { List<String> warnings=checker.checkSoft(s,t); if(warnings.isEmpty()) clean.add(t); else soft.add(t); }
        clean.addAll(soft); return clean;
    }
    private void fail(Session s,ProblemType type,String reason) { report.addProblem(new SchedulingProblem(s,type,reason)); report.log.add("[FAIL] "+s.id()+" · "+type+" · "+reason); }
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

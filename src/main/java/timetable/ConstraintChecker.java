package timetable;

import java.util.*;

final class ConstraintChecker {
    private final DataStore store; private final Timetable timetable;
    ConstraintChecker(DataStore store, Timetable timetable) { this.store=store; this.timetable=timetable; }
    List<Violation> checkHard(Session session, TimeSlot slot, Room room, Assignment ignored) {
        List<Violation> v=new ArrayList<>();
        add(v,checkWorkingHours(slot)); add(v,checkFixedTime(session,slot)); add(v,checkInstructorAvailability(session,slot));
        add(v,checkInstructorConflict(session,slot,ignored)); add(v,checkYearGroupConflict(session,slot,ignored));
        add(v,checkRoomCapacity(session,room)); add(v,checkRoomType(session,room));
        add(v,checkMandatoryRoom(session,room)); add(v,checkRoomAvailability(room,slot)); add(v,checkRoomConflict(session,room,slot,ignored));
        return v;
    }
    private void add(List<Violation> list, Violation v) { if(v!=null) list.add(v); }
    Violation checkInstructorConflict(Session s,TimeSlot slot,Assignment ignored) {
        for(Assignment a:timetable.all()) if(a!=ignored && a.session.course.instructorId.equals(s.course.instructorId) && a.slot.overlaps(slot)) return new Violation("HC-01","Instructor is already teaching "+a.session.id()+" at this time"); return null;
    }
    Violation checkRoomConflict(Session s,Room room,TimeSlot slot,Assignment ignored) {
        for(Assignment a:timetable.all()) if(a!=ignored && a.room.id.equals(room.id) && a.slot.overlaps(slot)) return new Violation("HC-02","Room "+room.id+" is already occupied"); return null;
    }
    Violation checkYearGroupConflict(Session s,TimeSlot slot,Assignment ignored) {
        for(Assignment a:timetable.all()) if(a!=ignored && a.session.course.year==s.course.year && a.slot.overlaps(slot)) return new Violation("HC-03","Year group "+s.course.year+" already has "+a.session.id()); return null;
    }
    Violation checkWorkingHours(TimeSlot slot) { return slot.isWithinWorkingHours()?null:new Violation("HC-04","Session must be Monday-Friday, 09:00-17:00"); }
    Violation checkRoomCapacity(Session s,Room r) { return r.capacity>=s.course.students?null:new Violation("HC-05","Room "+r.id+" capacity "+r.capacity+" is below "+s.course.students); }
    Violation checkRoomType(Session s,Room r) { return r.type==s.requiredRoomType?null:new Violation("HC-06","Session requires "+s.requiredRoomType+", room "+r.id+" is "+r.type); }
    Violation checkInstructorAvailability(Session s,TimeSlot slot) { Instructor i=store.instructors.get(s.course.instructorId); return i!=null&&i.isUnavailable(slot)?new Violation("HC-07","Instructor "+i.name+" is unavailable at "+slot):null; }
    Violation checkFixedTime(Session s,TimeSlot slot) {
        SpecialRequest r=fixedRequest(s); if(r==null||!r.mandatory()) return null;
        try { return TimeSlot.parse(r.value).equalsSlot(slot)?null:new Violation("HC-08","Mandatory fixed time is "+r.value); }
        catch(Exception e) { return new Violation("HC-08","Invalid mandatory fixed time: "+r.value); }
    }
    Violation checkRoomAvailability(Room r,TimeSlot slot) { return r.isUnavailable(slot)?new Violation("HC-09","Room "+r.id+" is unavailable at "+slot):null; }
    private Violation checkMandatoryRoom(Session s,Room r) {
        SpecialRequest req=roomRequest(s); if(req!=null&&req.mandatory()&&!req.value.equalsIgnoreCase(r.id)) return new Violation("MR-01","Mandatory room is "+req.value); return null;
    }
    List<String> checkSoft(Session s,TimeSlot slot) { return checkSoft(s,slot,null); }
    /** @param ignored assignment being moved (manual edit); it is not counted when looking for gaps. */
    List<String> checkSoft(Session s,TimeSlot slot,Assignment ignored) {
        List<String> w=new ArrayList<>();
        // SC-01: any LAB_BEFORE_THEORY request (mandatory or preferred) allows the laboratory to precede the theory block.
        boolean labMayPrecede=!store.requestsFor(s.course.code,RequestType.LAB_BEFORE_THEORY).isEmpty();
        if(!labMayPrecede) {
            if(s.type==SessionType.LABORATORY) {
                Assignment theory=timetable.find(s.course.code+"-T");
                if(theory!=null && startsBefore(slot,theory.slot)) w.add("SC-01: Laboratory is before theory");
            } else {
                Assignment lab=timetable.find(s.course.code+"-L");
                if(lab!=null && startsBefore(lab.slot,slot)) w.add("SC-01: Theory would be after its laboratory");
            }
        }
        Instructor instructor=store.instructors.get(s.course.instructorId);
        if(instructor!=null&&!instructor.prefers(slot)) w.add("SC-02: Slot is outside instructor preferred times");
        if(instructor!=null&&instructor.prefersUnavailable(slot)) w.add("SC-02: Slot overlaps a preferred instructor-unavailability period");
        SpecialRequest preferredFixed=fixedRequest(s);
        if(preferredFixed!=null&&!preferredFixed.mandatory()) {
            try { if(!TimeSlot.parse(preferredFixed.value).equalsSlot(slot)) w.add("SC-02: Preferred session time was not used"); } catch(Exception invalidTime) { /* reported while loading */ }
        }
        // SC-03: mark the hours of the year group on that day (with the new slot) and look for an empty hour between the first and last session.
        boolean[] busy=new boolean[17]; boolean hadGap=false, others=false;
        for(Assignment a:timetable.byYear(s.course.year)) if(a!=ignored && a.session!=s && a.slot.day()==slot.day()) { others=true; for(int h=a.slot.startHour();h<a.slot.endHour();h++) busy[h]=true; }
        if(others) {
            hadGap=hasGap(busy);
            for(int h=slot.startHour();h<slot.endHour()&&h<17;h++) busy[h]=true;
            if(!hadGap&&hasGap(busy)) w.add("SC-03: Slot creates a gap in year group "+s.course.year+" timetable on "+slot.day().name().substring(0,3));
        }
        return w;
    }
    private static boolean hasGap(boolean[] busy) {
        int first=-1,last=-1; for(int h=9;h<17;h++) if(busy[h]) { if(first<0) first=h; last=h; }
        for(int h=first+1;first>=0&&h<last;h++) if(!busy[h]) return true; return false;
    }
    private static boolean startsBefore(TimeSlot a,TimeSlot b) {
        return a.day().getValue()<b.day().getValue() || (a.day()==b.day()&&a.startHour()<b.startHour());
    }
    SpecialRequest fixedRequest(Session s) {
        SpecialRequest r=store.requestFor(s.id(),RequestType.FIXED_TIME); if(r==null) r=store.requestFor(s.course.code,RequestType.FIXED_TIME); return r;
    }
    SpecialRequest roomRequest(Session s) { SpecialRequest r=store.requestFor(s.id(),RequestType.SPECIFIC_ROOM); if(r==null) r=store.requestFor(s.course.code,RequestType.SPECIFIC_ROOM); return r; }
}

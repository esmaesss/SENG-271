package timetable;

import java.util.*;

/** Another complete set of assignments that satisfies every hard constraint, with its soft score and its differences. */
final class AlternativeTimetable {
    final List<Assignment> assignments;
    final List<String> softWarnings;
    /** Sessions moved compared with the timetable currently shown, e.g. "SENG302-L: THU 13:00-15:00 · B201 → FRI 09:00-11:00 · B203". */
    final List<String> differences = new ArrayList<>();

    AlternativeTimetable(List<Assignment> assignments, List<String> softWarnings) {
        this.assignments = List.copyOf(assignments);
        this.softWarnings = List.copyOf(softWarnings);
    }

    /** Number of soft-constraint warnings (SC-01..SC-03); lower is better. */
    int softScore() { return softWarnings.size(); }

    Assignment find(String sessionId) {
        return assignments.stream().filter(a -> a.session.id().equalsIgnoreCase(sessionId)).findFirst().orElse(null);
    }

    void compareWith(List<Assignment> current) {
        differences.clear();
        Map<String, Assignment> now = new TreeMap<>();
        for (Assignment a : current) now.put(a.session.id(), a);
        Map<String, Assignment> mine = new TreeMap<>();
        for (Assignment a : assignments) mine.put(a.session.id(), a);
        for (String id : mine.keySet()) {
            Assignment a = now.get(id), b = mine.get(id);
            if (a == null) differences.add(id + ": not scheduled → " + b.slot + " · " + b.room.id);
            else if (!a.slot.equalsSlot(b.slot) || !a.room.id.equals(b.room.id))
                differences.add(id + ": " + a.slot + " · " + a.room.id + " → " + b.slot + " · " + b.room.id);
        }
        for (String id : now.keySet()) if (!mine.containsKey(id)) differences.add(id + ": " + now.get(id).slot + " → not scheduled");
    }
}

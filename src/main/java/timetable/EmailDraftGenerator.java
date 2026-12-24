package timetable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

final class EmailDraftGenerator {
    String generateDraft(SchedulingProblem problem, TimeSlot suggested) {
        Session s = problem.session;
        String kind = s.type == SessionType.THEORY ? "Theory" : "Laboratory";
        String roomType = s.requiredRoomType == RoomType.LABORATORY ? "Computer Laboratory" : "Classroom";
        return "To: Student Affairs Office\nSubject: Classroom Request – " + s.course.code + " (" + kind + ")\n\n"
                + "Dear Student Affairs Office,\n\n"
                + "We are preparing the department course timetable for the upcoming semester.\n"
                + "A suitable classroom could not be assigned for the following session:\n\n"
                + "Course: " + s.course.code + " – " + s.course.title + " (" + kind + ")\n"
                + "Year group: " + s.course.year + "\n"
                + "Number of Students: " + s.course.students + "\n"
                + "Required Room Type: " + roomType + "\n"
                + "Duration: " + s.duration + " hour" + (s.duration == 1 ? "" : "s") + "\n"
                + "Preferred Time: " + (suggested == null ? "To be determined" : describe(suggested)) + "\n\n"
                + "We kindly request your assistance in identifying an available room\nthat meets these requirements.\n\n"
                + "Best regards,\nDepartment Timetable Coordinator\n";
    }

    private static String describe(TimeSlot t) {
        String day = t.day().name().charAt(0) + t.day().name().substring(1).toLowerCase(java.util.Locale.ROOT);
        return day + ", " + TimeSlot.fmt(t.startHour()) + "–" + TimeSlot.fmt(t.endHour());
    }

    /** One file per session (e.g. classroom_request_SENG101-T.txt), so the theory and lab drafts of a course never overwrite each other. */
    Path saveDraft(SchedulingProblem problem, String draft, Path output) throws IOException {
        Files.createDirectories(output);
        Path path = output.resolve(fileName(problem.session));
        Files.writeString(path, draft, StandardCharsets.UTF_8);
        return path;
    }

    static String fileName(Session session) { return "classroom_request_" + session.id() + ".txt"; }
}

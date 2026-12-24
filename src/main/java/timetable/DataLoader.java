package timetable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

final class DataLoader {
    record LoadSummary(int courses, int instructors, int rooms, int requests, List<String> warnings, List<String> errors) {}
    LoadSummary loadAll(Path dataDir, DataStore store) {
        store.clear(); List<String> errors=new ArrayList<>();
        readInstructors(dataDir.resolve("instructors.txt"),store,errors);
        readCourses(dataDir.resolve("courses.csv"),store,errors);
        readRooms(dataDir.resolve("rooms.csv"),store,errors);
        // Cross-check the two files only when both produced records; otherwise the missing file is the one root cause.
        if(!store.courses.isEmpty()) {
            for(Instructor instructor:store.instructors.values()) for(String code:instructor.assignedCourses)
                if(!store.courses.containsKey(code)) store.warnings.add("instructors.txt: course "+code+" listed for "+instructor.id
                        +" was not found in courses.csv -> courses.csv takes precedence");
            for(Course c:store.courses.values()) {
                Instructor in=store.instructors.get(c.instructorId);
                if(in!=null&&!in.assignedCourses.isEmpty()&&!in.assignedCourses.contains(c.code)) store.warnings.add("courses.csv: "+c.code
                        +" is taught by "+c.instructorId+" but instructors.txt does not list it for "+c.instructorId+" -> courses.csv takes precedence");
            }
        }
        readConstraints(dataDir.resolve("constraints.txt"),store,errors);
        return new LoadSummary(store.courses.size(),store.instructors.size(),store.rooms.size(),store.requests.size(),List.copyOf(store.warnings),List.copyOf(errors));
    }
    private List<String> lines(Path path, DataStore store, List<String> errors) {
        try { if (!Files.exists(path)) { errors.add("File " + path + " not found"); return List.of(); }
            return Files.readAllLines(path, StandardCharsets.UTF_8);
        } catch(IOException e) { errors.add("Cannot read " + path + ": " + e.getMessage()); return List.of(); }
    }
    private void readInstructors(Path p, DataStore s, List<String> errors) {
        List<String> lines=lines(p,s,errors);
        for(int i=0;i<lines.size();i++) { String line=lines.get(i).trim(); if(line.isEmpty()||line.startsWith("#")) continue;
            try { String[] f=line.split("\\|",-1); if(f.length!=5) throw new IllegalArgumentException("expected 5 fields, found "+f.length);
                String id=f[0].trim(), name=f[1].trim(); if(id.isEmpty()||name.isEmpty()) throw new IllegalArgumentException("id/name cannot be empty");
                if(s.instructors.containsKey(id)) throw new IllegalArgumentException("duplicate instructor id "+id);
                Instructor in=new Instructor(id,name);
                if(!f[2].trim().isBlank()&&!f[2].trim().equals("-")) for(String code:f[2].trim().split(",")) in.assignedCourses.add(code.trim());
                parseAvailability(f[3].trim(),in.unavailable);
                parsePreferred(f[4].trim(),in.preferred); s.instructors.put(id,in);
            } catch(Exception ex) { s.warnings.add("instructors.txt, line "+(i+1)+": "+ex.getMessage()+" -> record skipped"); }
        }
    }
    private void readCourses(Path p, DataStore s, List<String> errors) {
        List<String> lines = lines(p, s, errors);
        boolean noInstructors = s.instructors.isEmpty();
        int skippedForNoInstructors = 0;
        // Unknown instructor ids are grouped so that one missing instructor gives one message, not one per course.
        Map<String, List<Integer>> unknownInstructor = new LinkedHashMap<>();
        boolean firstRecord = true;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split(",", -1);
            boolean header = firstRecord && f.length == 8 && looksLikeHeader(f[7], f[2], f[4], f[5], f[6]);
            firstRecord = false;
            if (header) continue;
            try {
                if (f.length != 8) throw new IllegalArgumentException("expected 8 fields, found " + f.length);
                String code = f[0].trim(), title = f[1].trim(), instructor = f[3].trim();
                int year = number(f[2], "year"), theory = number(f[4], "theory hours");
                int lab = number(f[5], "lab hours"), students = number(f[6], "students");
                if (code.isEmpty() || title.isEmpty()) throw new IllegalArgumentException("course code/title cannot be empty");
                if (year < 1 || year > 4) throw new IllegalArgumentException("year must be 1-4");
                if (theory < 0 || theory > 8 || lab < 0 || lab > 8 || theory + lab < 1)
                    throw new IllegalArgumentException("hours must be 0-8 and total at least 1");
                if (students <= 0) throw new IllegalArgumentException("students must be > 0");
                RoomType type = roomType(f[7]);
                if (s.courses.containsKey(code)) throw new IllegalArgumentException("duplicate course code " + code);
                if (noInstructors) { skippedForNoInstructors++; continue; }
                if (!s.instructors.containsKey(instructor)) { unknownInstructor.computeIfAbsent(instructor, k -> new ArrayList<>()).add(i + 1); continue; }
                s.courses.put(code, new Course(code, title, year, instructor, theory, lab, students, type));
            } catch (Exception ex) {
                s.warnings.add("courses.csv, line " + (i + 1) + ": " + ex.getMessage() + " -> record skipped");
            }
        }
        for (Map.Entry<String, List<Integer>> e : unknownInstructor.entrySet()) {
            List<Integer> at = e.getValue();
            if (at.size() == 1) s.warnings.add("courses.csv, line " + at.get(0) + ": instructor " + e.getKey() + " not found -> record skipped");
            else s.warnings.add("courses.csv, lines " + joinNumbers(at) + ": instructor " + e.getKey()
                    + " not found in instructors.txt -> " + at.size() + " records skipped");
        }
        if (skippedForNoInstructors > 0)
            s.warnings.add("courses.csv: " + skippedForNoInstructors + " course record(s) skipped because no instructors were loaded"
                    + " (root cause: instructors.txt is missing or has no valid records)");
    }
    /**
     * A first line is a header only if its room-type column is not a room type and none of its number columns
     * holds a number. A headerless file therefore keeps its first record, and a broken first record is still
     * reported as an invalid line instead of being skipped silently.
     */
    private static boolean looksLikeHeader(String roomTypeField, String... numberFields) {
        try { roomType(roomTypeField); return false; } catch (IllegalArgumentException notARoomType) { /* continue */ }
        for (String n : numberFields) if (n.trim().matches("-?\\d+")) return false;
        return true;
    }
    private static String joinNumbers(List<Integer> numbers) {
        return String.join(", ", numbers.stream().map(String::valueOf).toList());
    }
    private void readRooms(Path p, DataStore s, List<String> errors) {
        List<String> lines = lines(p, s, errors);
        boolean firstRecord = true;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split(",", -1);
            boolean header = firstRecord && f.length == 4 && looksLikeHeader(f[1], f[2]);
            firstRecord = false;
            if (header) continue;
            try {
                if (f.length != 4) throw new IllegalArgumentException("expected 4 fields, found " + f.length);
                String id = f[0].trim();
                RoomType type = roomType(f[1]);
                int cap = number(f[2], "capacity");
                if (id.isEmpty() || cap <= 0) throw new IllegalArgumentException("room id/capacity invalid");
                if (s.rooms.containsKey(id)) throw new IllegalArgumentException("duplicate room id " + id);
                Room room = new Room(id, type, cap);
                parseRanges(f[3].trim(), room.unavailable);
                s.rooms.put(id, room);
            } catch (Exception ex) {
                s.warnings.add("rooms.csv, line " + (i + 1) + ": " + ex.getMessage() + " -> record skipped");
            }
        }
    }
    private void readConstraints(Path p, DataStore s, List<String> errors) {
        List<String> lines=lines(p,s,errors);
        int skippedForNoCourses=0;
        for(int i=0;i<lines.size();i++) { String line=lines.get(i).trim(); if(line.isEmpty()||line.startsWith("#")) continue;
            // Without courses every request would fail with its own "course not found"; report the root cause once instead.
            if(s.courses.isEmpty()) { skippedForNoCourses++; continue; }
            try { String[] f=line.split("\\|",-1); if(f.length!=4) throw new IllegalArgumentException("expected 4 fields, found "+f.length);
                RequestType type=enumValue(RequestType.class,f[0],"request type"); String target=f[1].trim();
                Priority priority=enumValue(Priority.class,f[2],"priority"); String value=f[3].trim();
                boolean sessionTarget=target.toUpperCase(Locale.ROOT).endsWith("-T")||target.toUpperCase(Locale.ROOT).endsWith("-L");
                String courseCode=sessionTarget?target.substring(0,target.length()-2):target;
                Course course=s.courses.get(courseCode);
                if(course==null) throw new IllegalArgumentException("course \""+courseCode+"\" not found");
                if(type==RequestType.INSTRUCTOR_UNAVAILABLE) {
                    Instructor in=s.instructors.get(course.instructorId); if(priority==Priority.MANDATORY) parseAvailability(value,in.unavailable); else parseAvailability(value,in.preferredUnavailable);
                } else if(type==RequestType.FIXED_TIME) {
                    TimeSlot.parse(value); // invalid times are reported here, with the line number
                    // A course-level target means its theory block (or its lab block if the course has no theory).
                    if(!sessionTarget) target=courseCode+(course.theoryHours>0?"-T":"-L");
                    int hours=target.toUpperCase(Locale.ROOT).endsWith("-T")?course.theoryHours:course.labHours;
                    if(hours==0) throw new IllegalArgumentException(target+" has no such block in courses.csv");
                    if(TimeSlot.parse(value).duration()!=hours) throw new IllegalArgumentException("fixed time "+value+" lasts "+TimeSlot.parse(value).duration()+" h but "+target+" is a "+hours+" h block");
                } else if(type==RequestType.SPECIFIC_ROOM) {
                    Room room=s.rooms.get(value); if(room==null) throw new IllegalArgumentException("room \""+value+"\" not found");
                    // A course-level target means the block whose room type matches the requested room (e.g. "SENG401 must use Laboratory B202").
                    if(!sessionTarget) target=courseCode+(room.type==RoomType.CLASSROOM?"-T":"-L");
                } else if(type==RequestType.LAB_BEFORE_THEORY) target=courseCode;
                s.requests.add(new SpecialRequest(type,target,priority,value));
            } catch(Exception ex) { s.warnings.add("constraints.txt, line "+(i+1)+": "+ex.getMessage()+" -> request ignored"); }
        }
        if(skippedForNoCourses>0) s.warnings.add("constraints.txt: "+skippedForNoCourses+" request(s) ignored because no courses were loaded"
                +(s.instructors.isEmpty()?" (root cause: instructors.txt is missing or has no valid records)":" (root cause: courses.csv is missing or has no valid records)"));
    }
    private static int number(String raw,String field) {
        String v=raw.trim();
        try { return Integer.parseInt(v); } catch(NumberFormatException e) { throw new IllegalArgumentException("invalid value \""+v+"\" for "+field); }
    }
    private static RoomType roomType(String raw) { return enumValue(RoomType.class,raw,"room type"); }
    private static <E extends Enum<E>> E enumValue(Class<E> type,String raw,String field) {
        String v=raw.trim();
        try { return Enum.valueOf(type,v.toUpperCase(Locale.ROOT)); }
        catch(IllegalArgumentException e) { throw new IllegalArgumentException("invalid "+field+" \""+v+"\" (expected one of "+Arrays.toString(type.getEnumConstants())+")"); }
    }
    private void parseAvailability(String text,List<TimeSlot> out) {
        if(text.isBlank()||text.equals("-")) return;
        if(text.toUpperCase(Locale.ROOT).startsWith("ONLY ")) {
            Set<String> allowed=new HashSet<>();
            for(String d:text.substring(5).split(",")) allowed.add(TimeSlot.parseDay(d).name().substring(0,3));
            for(String d:List.of("MON","TUE","WED","THU","FRI")) if(!allowed.contains(d)) out.add(new TimeSlot(TimeSlot.parseDay(d),9,8));
            return;
        }
        parseRanges(text,out);
    }
    private void parsePreferred(String text,List<TimeSlot> out) {
        if(text.isBlank()||text.equals("-")) return;
        if(text.equalsIgnoreCase("MORNING")) { for(String d:List.of("MON","TUE","WED","THU","FRI")) out.add(new TimeSlot(TimeSlot.parseDay(d),9,3)); }
        else if(text.equalsIgnoreCase("AFTERNOON")) { for(String d:List.of("MON","TUE","WED","THU","FRI")) out.add(new TimeSlot(TimeSlot.parseDay(d),13,4)); }
        else parseRanges(text,out);
    }
    private void parseRanges(String text,List<TimeSlot> out) {
        if(text.isBlank()||text.equals("-")) return;
        for(String part:text.split(";")) { String v=part.trim(); if(v.matches("(?i)(MON|TUE|WED|THU|FRI)")) out.add(new TimeSlot(TimeSlot.parseDay(v),9,8)); else out.add(TimeSlot.parse(v)); }
    }
}

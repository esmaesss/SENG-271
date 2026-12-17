package timetable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.DayOfWeek;
import java.util.*;

final class TimetablePrinter {
    private static final String[] DAYS={"Monday","Tuesday","Wednesday","Thursday","Friday"};
    private final DataStore store;
    TimetablePrinter(DataStore store) { this.store=store; }

    /** Instructor name for display; falls back to the identifier. */
    String instructorName(Course c) { Instructor i=store==null?null:store.instructors.get(c.instructorId); return i==null?c.instructorId:i.name; }

    String allSessions(Timetable timetable) {
        StringBuilder b=new StringBuilder("SCHEDULED SESSIONS\n");
        b.append(String.format("%-12s %-34s %-5s %-5s %-12s %-8s %-20s%n","SESSION","COURSE","YEAR","DAY","TIME","ROOM","INSTRUCTOR"));
        for(Assignment a:sorted(timetable.all())) b.append(String.format("%-12s %-34s %-5d %-5s %-12s %-8s %-20s%n",a.session.id(),a.session.course.title,a.session.course.year,a.slot.day().name().substring(0,3),TimeSlot.fmt(a.slot.startHour())+"-"+TimeSlot.fmt(a.slot.endHour()),a.room.id,instructorName(a.session.course)));
        return b.toString();
    }
    /** Weekly grid of one year group (8 one-hour rows x 5 days), followed by session details and unscheduled sessions. */
    String year(Timetable timetable,SchedulingReport report,int year) {
        String[][] grid=new String[8][5];
        for(String[] row:grid) Arrays.fill(row,"");
        List<Assignment> list=timetable.byYear(year);
        for(Assignment a:list) for(int h=a.slot.startHour();h<a.slot.endHour();h++) {
            int r=h-9, c=a.slot.day().getValue()-DayOfWeek.MONDAY.getValue();
            if(r>=0&&r<8&&c>=0&&c<5) grid[r][c]=(grid[r][c].isEmpty()?"":grid[r][c]+"/")+a.session.id()+" "+a.room.id;
        }
        int w=16; for(String[] row:grid) for(String cell:row) w=Math.max(w,cell.length());
        String sep="+-------------+"+("-".repeat(w+2)+"+").repeat(5)+"\n";
        StringBuilder b=new StringBuilder("WEEKLY TIMETABLE - YEAR "+year+"\n").append(sep).append(String.format("| %-11s |","Time"));
        for(String d:DAYS) b.append(String.format(" %-"+w+"s |",d));
        b.append('\n').append(sep);
        for(int r=0;r<8;r++) { b.append(String.format("| %-11s |",TimeSlot.fmt(9+r)+"-"+TimeSlot.fmt(10+r))); for(int c=0;c<5;c++) b.append(String.format(" %-"+w+"s |",grid[r][c])); b.append('\n'); }
        b.append(sep).append("T = Theory, L = Laboratory\n\nSession details:\n");
        for(Assignment a:list) b.append(String.format("  %-11s %-34s %-20s %-16s %-6s%n",a.session.id(),a.session.course.title,instructorName(a.session.course),a.slot,a.room.id));
        if(list.isEmpty()) b.append("  (none)\n");
        b.append("\nNot scheduled for Year ").append(year).append(":\n"); boolean any=false;
        for(SchedulingProblem p:report.problems) if(p.session.course.year==year) { any=true; b.append("  "+p.session.id()+" ("+p.session.duration+" h) · "+p.type+" · "+p.reason+"\n"); }
        if(!any) b.append("  (none)\n");
        return b.toString();
    }
    String unscheduled(SchedulingReport report) {
        StringBuilder b=new StringBuilder("UNSCHEDULED SESSIONS\n");
        for(ProblemType t:ProblemType.values()) { b.append("\n").append(t).append("\n"); List<SchedulingProblem> ps=report.byType(t); if(ps.isEmpty()) b.append("  (none)\n");
            for(SchedulingProblem p:ps) b.append("  "+p.session.id()+" · Year "+p.session.course.year+" · "+p.session.duration+"h · "+p.session.course.students+" students · "+p.reason+"\n"); }
        if(!report.byType(ProblemType.NO_ROOM).isEmpty()) b.append("\n-> NO_ROOM sessions can be solved with a classroom request.\n");
        b.append("\nWARNINGS\n"); if(report.warnings.isEmpty()) b.append("  (none)\n"); report.warnings.forEach(w->b.append("  ").append(w).append('\n')); return b.toString();
    }
    void save(Timetable timetable,SchedulingReport report,Path output) throws IOException {
        Files.createDirectories(output); StringBuilder text=new StringBuilder("DEPARTMENT COURSE TIMETABLE\n\n").append(allSessions(timetable)).append("\n").append(unscheduled(report));
        for(int y=1;y<=4;y++) text.append("\n").append(year(timetable,report,y));
        Files.writeString(output.resolve("timetable.txt"),text,StandardCharsets.UTF_8);
        StringBuilder csv=new StringBuilder("session,courseTitle,year,instructor,day,start,end,room\n");
        for(Assignment a:sorted(timetable.all())) csv.append(csv(a.session.id())).append(',').append(csv(a.session.course.title)).append(',').append(a.session.course.year).append(',').append(csv(instructorName(a.session.course))).append(',').append(a.slot.day()).append(',').append(TimeSlot.fmt(a.slot.startHour())).append(',').append(TimeSlot.fmt(a.slot.endHour())).append(',').append(csv(a.room.id)).append('\n');
        Files.writeString(output.resolve("timetable.csv"),csv,StandardCharsets.UTF_8);
    }
    private static List<Assignment> sorted(List<Assignment> all) {
        return all.stream().sorted(Comparator.comparingInt((Assignment a)->a.session.course.year).thenComparing(a->a.slot.day()).thenComparingInt(a->a.slot.startHour())).toList();
    }
    private String csv(String s) { return "\""+s.replace("\"","\"\"")+"\""; }
}

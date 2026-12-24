package timetable;

import javax.swing.*;
import javax.swing.table.TableModel;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * End-to-end tests that drive the real Swing user interface ({@link MainFrame}).
 *
 * <p>The test opens the application window, presses the same buttons a coordinator would press,
 * selects table rows, fills the Day / Start hour / Room dialogs, answers confirmation dialogs and
 * reads back what the window shows (dialog texts, calendar cells, tables, exported files).
 * Each test is mapped to the assignment's "Suggested Test Scenarios" (Section 9) and to SRS v2
 * requirement identifiers.
 *
 * <p>Usage (from the project root, a desktop session is required):
 * {@code java -cp build/test-classes timetable.UiTest .}
 *
 * <p>The project's {@code data/} folder is only read. Scenario inputs come from
 * {@code tests/data/scenarios}; files are written to {@code build/test-output/ui}; screenshots of
 * the window are written to {@code tests/results/screenshots}.
 */
public final class UiTest {
    private static MainFrame frame;
    private static Path root, out, shots;
    private static int passed = 0, failed = 0;
    private static final Set<JOptionPane> handledDialogs = Collections.newSetFromMap(new IdentityHashMap<>());

    public static void main(String[] args) throws Exception {
        root = Path.of(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize();
        out = root.resolve("build/test-output/ui");
        shots = root.resolve("tests/results/screenshots");
        Files.createDirectories(out);
        Files.createDirectories(shots);
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        System.out.println("=== UiTest — Swing end-to-end tests (project root: .)");

        open(root.resolve("data"));

        // T0 ---------------------------------------------------------------- navigation
        String sidebar = get(() -> btn("Overview").getBackground() + " / " + btn("Overview").getForeground());
        check("T0", "Sidebar navigation is readable: active item blue with white text", "FR-60, NFR-02",
                get(() -> btn("Overview").getBackground().equals(new Color(49, 101, 232)) && btn("Overview").getForeground().equals(Color.WHITE)),
                sidebar);

        // T1 ---------------------------------------------------------------- load
        click("Load input data");
        click("Load data from ./data");
        JOptionPane p = dialog();
        String load = text(p);
        close(p, 0);
        check("T1", "Load input data and show counts", "FR-01, FR-03, FR-04, FR-05, FR-09, FR-62",
                load.contains("courses: 6") && load.contains("instructors: 6") && load.contains("rooms: 6")
                        && load.contains("requests: 5") && load.contains("Warnings: 0"), load);

        // T2 ---------------------------------------------------------------- generate
        click("Generate timetable");
        click("Generate weekly timetable");
        p = dialog();
        String gen = text(p);
        close(p, 0);
        click("Overview");
        screenshot("01_overview_after_generation");
        String log = get(() -> ((JTextArea) components().stream().filter(c -> c instanceof JTextArea).findFirst().orElseThrow()).getText());
        check("T2", "Automatic generation schedules all 11 sessions, fixed-time session first", "FR-18, FR-19, FR-28 / Scenarios 1, 7",
                gen.contains("11 total · 11 scheduled · 0 unscheduled")
                        && log.contains("[OK] SENG301-T → WED 13:00-16:00 · A201 (fixed by request)")
                        && log.indexOf("SENG301-T") < log.indexOf("SENG102-T"), gen);
        check("T2b", "Generation log shows that alternative slots and rooms were tried", "FR-23, FR-28 / Scenario 9",
                log.contains("rejected attempts"),
                log.lines().filter(l -> l.contains("rejected attempts")).findFirst().orElse("none"));

        // T3 ---------------------------------------------------------------- weekly views
        click("Weekly timetable");
        selectYear(2);
        screenshot("02_year2_calendar");
        check("T3", "Weekly calendar filtered to Year 2 is correct", "FR-41, FR-56",
                cell(0, 1).contains("SENG201-T") && cell(0, 2).contains("SENG202-T") && cell(3, 1).contains("SENG201-L")
                        && cell(3, 2).contains("SENG202-L") && cell(0, 3).isEmpty(),
                "Mon 09:00 = " + plain(cell(0, 1)) + " | Tue 09:00 = " + plain(cell(0, 2)) + " | Mon 12:00 = " + plain(cell(3, 1)));
        click("Show all years");
        screenshot("03_all_years_calendar");
        String mon13 = cell(4, 1);
        check("T3b", "All-years calendar shows sessions sharing an hour together", "FR-41, FR-56",
                mon13.contains("SENG102-T") && mon13.contains("SENG201-L") && mon13.contains("<hr>"), "Mon 13:00 = " + plain(mon13));
        int rows = get(() -> sessionTable().getRowCount());
        String instructor = get(() -> String.valueOf(sessionTable().getValueAt(0, 6)));
        check("T3c", "Session list shows every scheduled session with its details", "FR-42, FR-56",
                rows == 11 && instructor.startsWith("Dr."), rows + " rows, first instructor " + instructor);

        // T4-T11 ------------------------------------------------------------ manual modification
        String r;
        r = edit("SENG201-T", "WED", 13, "A101", 0);
        check("T4", "Edit rejected: instructor conflict (HC-01)", "FR-45, FR-46, NFR-06 / Scenario 2",
                r.contains("HC-01") && r.contains("REJECTED") && slot("SENG201-T").equals("MON 09:00-12:00"), r);
        check("T4b", "A rejected edit also lists valid options for the session", "FR-23, FR-45 / version 7",
                r.contains("Valid options instead") && r.contains("see Valid moves"), r);
        r = edit("SENG202-T", "WED", 9, "A101", 0);
        check("T5", "Edit rejected: room conflict (HC-02)", "FR-45, FR-46, NFR-06 / Scenario 3",
                r.contains("HC-02") && r.contains("REJECTED") && slot("SENG202-T").equals("TUE 09:00-12:00"), r);
        r = edit("SENG202-T", "MON", 11, "A102", 0);
        check("T6", "Edit rejected: year-group conflict (HC-03)", "FR-45, FR-46, NFR-06 / Scenario 4",
                r.contains("HC-03") && r.contains("REJECTED"), r);
        r = edit("SENG201-T", "FRI", 9, "A101", 0);
        check("T7", "Edit rejected: instructor unavailable (HC-07)", "FR-45, FR-46 / Scenario 6",
                r.contains("HC-07") && r.contains("REJECTED"), r);
        r = edit("SENG301-T", "THU", 9, "A201", 0);
        check("T8", "Edit rejected: mandatory fixed time (HC-08)", "FR-32, FR-45, FR-46 / Scenario 7",
                r.contains("HC-08") && r.contains("REJECTED"), r);
        r = edit("SENG302-L", "FRI", 9, "B202", 0);
        check("T9", "Edit rejected: room unavailable (HC-09)", "FR-45, FR-46",
                r.contains("HC-09") && r.contains("REJECTED"), r);
        r = edit("SENG202-L", "MON", 14, "B203", JOptionPane.NO_OPTION);
        check("T10", "Soft constraint SC-01 only warns; answering No keeps the assignment", "FR-47, NFR-06 / Scenario 8",
                r.contains("All hard constraints satisfied") && r.contains("SC-01") && !r.contains("SC-03")
                        && slot("SENG202-L").equals("TUE 12:00-14:00"), r);
        r = edit("SENG202-L", "THU", 9, "B203", 0);
        check("T11", "Valid manual change is applied", "FR-44 / Scenario 13",
                r.startsWith("ACCEPTED") && slot("SENG202-L").equals("THU 09:00-11:00") && find("SENG202-L").room.id.equals("B203"),
                r + ", now " + slot("SENG202-L"));

        // T12 --------------------------------------------------------------- remove and assign back
        click("Weekly timetable");
        click("Show all years");
        selectRow(sessionTable(), "SENG302-T");
        click("Remove selected");
        close(dialog(), JOptionPane.YES_OPTION);
        click("Unscheduled & warnings");
        screenshot("04_removed_session_listed");
        String removedType = get(() -> {
            JTable t = issuesTable();
            for (int i = 0; i < t.getRowCount(); i++) if ("SENG302-T".equals(t.getValueAt(i, 0))) return String.valueOf(t.getValueAt(i, 2));
            return "missing";
        });
        boolean removed = find("SENG302-T") == null && removedType.equals("REMOVED");
        selectRow(issuesTable(), "SENG302-T");
        click("Assign selected session manually");
        fill(dialog(), "TUE", 15, "A102");
        JOptionPane extra = dialog(1500);
        if (extra != null) close(extra, 0);
        Assignment back = find("SENG302-T");
        int issuesLeft = get(() -> issuesTable().getRowCount());
        check("T12", "Remove a session, see it as REMOVED, assign it back manually", "FR-43, FR-48, FR-49, FR-57 / Scenario 13",
                removed && back != null && back.slot.toString().equals("TUE 15:00-17:00") && issuesLeft == 0,
                "listed as " + removedType + ", assigned back to " + (back == null ? "-" : back.slot + " " + back.room.id) + ", issues left " + issuesLeft);

        // T13 --------------------------------------------------------------- export
        click("Export files");
        click("Save timetable files");
        p = dialog();
        String saved = text(p);
        close(p, 0);
        String txt = read(out.resolve("timetable.txt")), csv = read(out.resolve("timetable.csv"));
        check("T13", "Export writes timetable.txt and timetable.csv", "FR-58, FR-59",
                txt.contains("WEEKLY TIMETABLE - YEAR 1") && txt.contains("WEEKLY TIMETABLE - YEAR 4") && csv.lines().count() == 12,
                saved + " (csv lines " + csv.lines().count() + ")");

        // T19 --------------------------------------------------------------- alternative timetables
        click("Alternative timetables");
        screenshot("06_alternative_timetables");
        int altRows = get(() -> alternativesTable().getRowCount());
        String summary = get(() -> components().stream().filter(c -> c instanceof JLabel l && l.getText() != null && l.getText().contains("alternative timetables also satisfy"))
                .map(c -> ((JLabel) c).getText()).findFirst().orElse("missing"));
        String firstChange = get(() -> String.valueOf(alternativesTable().getValueAt(0, 3)));
        String before19 = timetableText();
        edt(() -> alternativesTable().setRowSelectionInterval(0, 0));
        click("Apply selected alternative");
        JOptionPane confirm = dialog();
        String confirmText = text(confirm);
        close(confirm, JOptionPane.YES_OPTION);
        String after19 = timetableText();
        int altRowsAfter = get(() -> alternativesTable().getRowCount());
        String firstAfter = get(() -> String.valueOf(alternativesTable().getValueAt(0, 3)));
        check("T19", "Alternative timetables are listed and one can be applied, keeping the old one to switch back", "FR-23, FR-44 / version 7",
                altRows == 5 && summary.contains("5 alternative timetables also satisfy every hard constraint") && confirmText.contains("Replace the current timetable")
                        && !after19.equals(before19) && altRowsAfter == 5 && !firstAfter.equals(firstChange) && get(() -> issuesTableRows()) == 0,
                altRows + " alternatives; applied: " + firstChange + " | now row 1: " + firstAfter);

        // T14-T15 ----------------------------------------------------------- scenario: capacity 90
        open(scenario("capacity-90"));
        loadAndGenerate();
        click("Unscheduled & warnings");
        screenshot("05_no_room_sessions");
        String issues = issuesText();
        check("T14", "Insufficient capacity: sessions listed as NO_ROOM with HC-05 reason", "FR-27, FR-38, FR-39, FR-43 / Scenarios 5, 10",
                issues.contains("SENG101-T NO_ROOM HC-05: no classroom with capacity >= 90")
                        && issues.contains("SENG101-L NO_ROOM HC-05: no laboratory with capacity >= 90"), issues);

        selectRow(issuesTable(), "SENG101-T");
        sleep(200);
        String why = get(() -> components().stream().filter(c -> c instanceof JTextArea a && a.getText().startsWith("SENG101-T · NO_ROOM"))
                .map(c -> ((JTextArea) c).getText()).findFirst().orElse("missing"));
        check("T20", "Selecting an unscheduled session shows its root cause and what would help", "FR-39, NFR-09 / version 7",
                why.contains("Root cause: the largest classroom in rooms.csv is A101 with 80 seats") && why.contains("What would help"), why);

        click("Classroom request");
        click("Create classroom request draft");
        // FR-40: only the two NO_ROOM sessions of this scenario may be offered.
        JOptionPane choose = dialog();
        Object[] options = get(choose::getSelectionValues);
        Object pick = Arrays.stream(options).filter(o -> o.toString().startsWith("SENG101-T")).findFirst().orElse(options[0]);
        edt(() -> choose.setInputValue(pick));
        close(choose, JOptionPane.OK_OPTION);
        JOptionPane draftDialog = dialog();
        String draft = text(draftDialog);
        close(draftDialog, JOptionPane.OK_OPTION);
        JOptionPane savedDialog = dialog();
        String savedMail = text(savedDialog);
        close(savedDialog, 0);
        check("T15", "Classroom request email is drafted for a NO_ROOM session and saved", "FR-40, FR-50, FR-51, FR-52, FR-53, FR-54 / Scenario 11",
                options.length == 2 && options[0].toString().startsWith("SENG101-T") && options[1].toString().startsWith("SENG101-L") && draft.contains("Number of Students: 90")
                        && draft.contains("Required Room Type: Classroom") && draft.contains("Preferred Time:")
                        && Files.exists(out.resolve("classroom_request_SENG101-T.txt")),
                "options " + Arrays.toString(options) + " | " + savedMail);
        System.out.println("      ----- generated email draft -----\n" + draft.indent(6) + "      ---------------------------------");

        // T16 --------------------------------------------------------------- scenario: fixed time vs HC-07
        open(scenario("fixed-time-conflict"));
        loadAndGenerate();
        click("Unscheduled & warnings");
        issues = issuesText();
        check("T16", "Mandatory fixed time that conflicts with HC-07 is reported, not forced", "FR-36, FR-38, FR-39 / Scenario 7",
                issues.startsWith("SENG301-T CONSTRAINT HC-07") && find("SENG301-T") == null, issues);

        // T17 --------------------------------------------------------------- scenario: invalid input
        open(scenario("invalid-input"));
        click("Load data from ./data");
        p = dialog();
        String bad = text(p);
        close(p, 0);
        check("T17", "Invalid records are reported with line numbers and the program keeps running", "FR-02, FR-07, FR-08, FR-11, NFR-01 / Scenario 12",
                get(frame::isDisplayable) && bad.contains("courses.csv, line 5: invalid value \"three\" for theory hours -> record skipped")
                        && bad.contains("course \"SENG999\" not found"), bad);

        // T18 --------------------------------------------------------------- scenario: missing file
        open(scenario("missing-rooms-file"));
        click("Load data from ./data");
        p = dialog();
        String missing = text(p);
        int type = get(p::getMessageType);
        close(p, 0);
        click("Generate weekly timetable");
        p = dialog();
        String refused = text(p);
        close(p, 0);
        check("T18", "Missing input file is reported, generation is refused, no crash", "FR-06, FR-18, NFR-01 / Scenario 12",
                missing.contains("rooms.csv not found") && type == JOptionPane.WARNING_MESSAGE
                        && refused.contains("Load valid courses") && get(frame::isDisplayable),
                missing.replace(root.toString(), ".") + " | generate: " + refused);

        System.out.println("=== UiTest result: " + passed + " passed, " + failed + " failed");
        edt(frame::dispose);
        System.exit(failed == 0 ? 0 : 1);
    }

    // ==================================================================== UI actions

    /** Opens a fresh application window that reads input from {@code dataDir}. */
    private static void open(Path dataDir) {
        if (frame != null) edt(frame::dispose);
        handledDialogs.clear();
        edt(() -> {
            frame = new MainFrame(dataDir, out);
            frame.setSize(1500, 950);
            frame.setVisible(true);
        });
        sleep(400);
    }

    private static void loadAndGenerate() {
        click("Load data from ./data");
        close(dialog(), 0);
        click("Generate weekly timetable");
        close(dialog(), 0);
    }

    /** Edits a scheduled session through "Weekly timetable → Edit selected" and returns the dialog text. */
    private static String edit(String session, String day, int hour, String room, int answerToSoftWarning) {
        click("Weekly timetable");
        click("Show all years");
        if (!selectRow(sessionTable(), session)) return "row not found";
        click("Edit selected");
        fill(dialog(), day, hour, room);
        JOptionPane result = dialog(1500);
        if (result == null) return "ACCEPTED (no dialog)";
        String t = text(result);
        close(result, answerToSoftWarning);
        return t;
    }

    /** Fills the Day / Start hour / Room form of the edit or assign dialog and presses OK. */
    private static void fill(JOptionPane p, String day, int hour, String roomId) {
        edt(() -> {
            List<JComboBox<?>> combos = new ArrayList<>();
            JSpinner spinner = null;
            for (Component c : components((Container) p.getMessage())) {
                if (c instanceof JComboBox<?> cb) combos.add(cb);
                if (c instanceof JSpinner s) spinner = s;
            }
            combos.get(0).setSelectedItem(day);
            spinner.setValue(hour);
            JComboBox<?> rooms = combos.get(1);
            for (int i = 0; i < rooms.getItemCount(); i++) if (((Room) rooms.getItemAt(i)).id.equals(roomId)) rooms.setSelectedIndex(i);
        });
        close(p, JOptionPane.OK_OPTION);
    }

    private static void click(String buttonText) {
        JButton b = btn(buttonText);
        SwingUtilities.invokeLater(b::doClick);
        sleep(250);
    }

    private static void selectYear(int year) {
        edt(() -> {
            @SuppressWarnings("unchecked")
            JComboBox<String> c = (JComboBox<String>) components().stream().filter(x -> x instanceof JComboBox).findFirst().orElseThrow();
            c.setSelectedIndex(year - 1);
        });
        sleep(200);
    }

    private static boolean selectRow(JTable t, String firstColumnValue) {
        return get(() -> {
            for (int r = 0; r < t.getRowCount(); r++)
                if (String.valueOf(t.getValueAt(r, 0)).equals(firstColumnValue)) { t.setRowSelectionInterval(r, r); return true; }
            return false;
        });
    }

    // ==================================================================== dialogs

    /** Waits for the next message/confirmation dialog the application opens. */
    private static JOptionPane dialog() {
        JOptionPane p = dialog(6000);
        if (p == null) throw new IllegalStateException("expected dialog did not appear");
        return p;
    }

    private static JOptionPane dialog(long timeoutMs) {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            JOptionPane p = get(() -> {
                for (Window w : Window.getWindows())
                    if (w instanceof JDialog d && d.isVisible())
                        for (Component c : components(d.getContentPane()))
                            if (c instanceof JOptionPane op && !handledDialogs.contains(op)) return op;
                return null;
            });
            if (p != null) { handledDialogs.add(p); sleep(150); return p; }
            sleep(80);
        }
        return null;
    }

    /** Presses a dialog button (OK = 0, YES = 0, NO = 1, ...). */
    private static void close(JOptionPane p, int value) {
        edt(() -> p.setValue(value));
        sleep(250);
    }

    private static String text(JOptionPane p) {
        return get(() -> {
            Object m = p.getMessage();
            if (m instanceof String s) return s;
            StringBuilder b = new StringBuilder();
            if (m instanceof Container c)
                for (Component x : components(c)) {
                    if (x instanceof JLabel l) b.append(l.getText()).append('\n');
                    if (x instanceof JTextArea a) b.append(a.getText()).append('\n');
                }
            return b.toString();
        });
    }

    // ==================================================================== reading the window

    private static List<Component> components() { return components(frame.getContentPane()); }

    private static List<Component> components(Container c) {
        List<Component> list = new ArrayList<>();
        for (Component x : c.getComponents()) {
            list.add(x);
            if (x instanceof Container k) list.addAll(components(k));
        }
        return list;
    }

    private static JButton btn(String text) {
        return get(() -> components().stream()
                .filter(c -> c instanceof JButton b && b.getText() != null && b.getText().contains(text))
                .map(c -> (JButton) c).findFirst().orElseThrow(() -> new IllegalStateException("button not found: " + text)));
    }

    private static JTable table(java.util.function.Predicate<JTable> test) {
        return get(() -> components().stream().filter(c -> c instanceof JTable t && test.test(t)).map(c -> (JTable) c).findFirst().orElseThrow());
    }

    private static JTable calendarTable() { return table(t -> t.getModel().getColumnName(0).equals("TIME")); }

    private static JTable sessionTable() { return table(t -> t.getModel().getColumnName(0).equals("Session") && t.getColumnCount() == 7); }

    private static JTable alternativesTable() { return table(t -> t.getModel().getColumnName(0).equals("#")); }

    private static int issuesTableRows() { return issuesTable().getRowCount(); }

    /** The window's timetable as text, read only to confirm what the screen shows. */
    private static String timetableText() {
        return get(() -> {
            var field = MainFrame.class.getDeclaredField("timetable");
            field.setAccessible(true);
            return ((Timetable) field.get(frame)).all().stream().map(a -> a.session.id() + "@" + a.slot + "@" + a.room.id).sorted().toList().toString();
        });
    }

    private static JTable issuesTable() { return table(t -> t.getModel().getColumnName(0).equals("Session") && t.getColumnCount() == 4); }

    private static String cell(int row, int col) {
        TableModel m = calendarTable().getModel();
        return get(() -> String.valueOf(m.getValueAt(row, col)));
    }

    private static String issuesText() {
        return get(() -> {
            JTable t = issuesTable();
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < t.getRowCount(); i++)
                b.append(t.getValueAt(i, 0)).append(' ').append(t.getValueAt(i, 2)).append(' ').append(t.getValueAt(i, 3)).append(" ; ");
            return b.length() == 0 ? "none" : b.toString();
        });
    }

    /** Reads the timetable the window is showing (used only to confirm what the UI displays). */
    private static Assignment find(String sessionId) {
        return get(() -> {
            var field = MainFrame.class.getDeclaredField("timetable");
            field.setAccessible(true);
            return ((Timetable) field.get(frame)).find(sessionId);
        });
    }

    private static String slot(String sessionId) {
        Assignment a = find(sessionId);
        return a == null ? "-" : a.slot.toString();
    }

    private static void screenshot(String name) {
        sleep(200);
        edt(() -> {
            Container c = frame.getContentPane();
            BufferedImage img = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            if (Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints") instanceof Map<?, ?> hints) g.addRenderingHints(hints);
            c.printAll(g);
            g.dispose();
            try { javax.imageio.ImageIO.write(img, "png", shots.resolve(name + ".png").toFile()); }
            catch (Exception e) { throw new RuntimeException(e); }
        });
    }

    // ==================================================================== helpers

    private static Path scenario(String name) { return root.resolve("tests/data/scenarios").resolve(name); }

    private static String read(Path file) throws Exception { return Files.exists(file) ? Files.readString(file) : ""; }

    private static String plain(String html) { return html.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim(); }

    private static void check(String id, String title, String refs, boolean ok, String detail) {
        if (ok) passed++; else failed++;
        System.out.printf("%s %s | %s | %s%n      -> %s%n", ok ? "PASS" : "FAIL", id, title, refs, detail.replace(root.toString(), ".").replaceAll("\\s+", " ").trim());
    }

    private static void edt(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) { r.run(); return; }
        try { SwingUtilities.invokeAndWait(r); } catch (Exception e) { throw new RuntimeException(e); }
    }

    private static <T> T get(Callable<T> c) {
        Object[] box = new Object[1];
        edt(() -> { try { box[0] = c.call(); } catch (Exception e) { throw new RuntimeException(e); } });
        @SuppressWarnings("unchecked") T t = (T) box[0];
        return t;
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}

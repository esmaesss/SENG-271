package timetable;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.IOException;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.util.*;
import java.util.List;

/** Java Swing desktop UI. Business rules remain in service/domain classes. */
@SuppressWarnings("serial")
final class MainFrame extends JFrame {
    private static final Color NAVY=new Color(18,31,56), BLUE=new Color(49,101,232), BG=new Color(245,247,251), INK=new Color(31,41,55), MUTED=new Color(111,123,143), WHITE=Color.WHITE;
    private static final Color NAV_TEXT=new Color(203,213,230), NAV_HOVER=new Color(36,54,90), BLUE_HOVER=new Color(37,84,204);
    private final Map<String,JButton> navButtons=new LinkedHashMap<>(); private String activeScreen="dashboard";
    private final Path dataDir, outputDir;
    private final DataStore store=new DataStore(); private final Timetable timetable=new Timetable();
    private final DataLoader loader=new DataLoader(); private final TimetablePrinter printer=new TimetablePrinter(store);
    private final EmailDraftGenerator emailGenerator=new EmailDraftGenerator();
    private Scheduler scheduler; private SchedulingReport report=new SchedulingReport();
    private final CardLayout cards=new CardLayout(); private final JPanel content=new JPanel(cards);
    private final JLabel status=new JLabel("Ready · Load your input files to begin");
    private final JLabel coursesValue=new JLabel("—"), roomsValue=new JLabel("—"), scheduledValue=new JLabel("—"), unscheduledValue=new JLabel("—");
    private final JTextArea logArea=new JTextArea();
    private final JComboBox<String> yearFilter=new JComboBox<>(new String[]{"Year 1","Year 2","Year 3","Year 4"});
    private final DefaultTableModel scheduleModel=new DefaultTableModel(new String[]{"Session","Course","Year","Day","Time","Room","Instructor"},0) { public boolean isCellEditable(int r,int c){return false;} };
    private final JTable scheduleTable=new JTable(scheduleModel);
    private final DefaultTableModel calendarModel=new DefaultTableModel(new String[]{"TIME","MONDAY","TUESDAY","WEDNESDAY","THURSDAY","FRIDAY"},0) { public boolean isCellEditable(int r,int c){return false;} };
    private final JTable calendarTable=new JTable(calendarModel);
    private final DefaultTableModel issueModel=new DefaultTableModel(new String[]{"Session","Year","Type","Reason"},0) { public boolean isCellEditable(int r,int c){return false;} };
    private final JTable issueTable=new JTable(issueModel);
    private final JTextArea whyArea=new JTextArea();
    private final JLabel alternativesSummary=new JLabel("Generate a timetable first.");
    private final DefaultTableModel alternativeModel=new DefaultTableModel(new String[]{"#","Soft warnings","Sessions moved","Changes compared with the current timetable"},0) { public boolean isCellEditable(int r,int c){return false;} };
    private final JTable alternativeTable=new JTable(alternativeModel);
    private final DefaultTableModel warningModel=new DefaultTableModel(new String[]{"Warnings (soft constraints and input data)"},0) { public boolean isCellEditable(int r,int c){return false;} };
    private final JTable warningTable=new JTable(warningModel);

    MainFrame(Path dataDir,Path outputDir) {
        super("SENG 271 · Department Timetable"); this.dataDir=dataDir; this.outputDir=outputDir;
        setDefaultCloseOperation(EXIT_ON_CLOSE); setMinimumSize(new Dimension(1120,740)); setSize(1320,850); setLocationRelativeTo(null);
        getContentPane().setBackground(BG); setLayout(new BorderLayout()); add(buildSidebar(),BorderLayout.WEST); add(buildMain(),BorderLayout.CENTER);
        refreshDashboard(); showScreen("dashboard");
    }
    private JPanel buildSidebar() {
        JPanel nav=new JPanel(); nav.setBackground(NAVY); nav.setPreferredSize(new Dimension(238,0)); nav.setLayout(new BoxLayout(nav,BoxLayout.Y_AXIS)); nav.setBorder(new EmptyBorder(26,18,20,18));
        JLabel brand=new JLabel("◈  SENG 271"); brand.setForeground(WHITE); brand.setFont(new Font("SansSerif",Font.BOLD,22)); nav.add(brand);
        JLabel sub=new JLabel("DEPARTMENT TIMETABLE"); sub.setForeground(new Color(159,177,207)); sub.setFont(new Font("SansSerif",Font.BOLD,9)); sub.setBorder(new EmptyBorder(5,3,28,0)); nav.add(sub);
        addNav(nav,"▦   Overview","dashboard"); addNav(nav,"⇧   Load input data","load"); addNav(nav,"✦   Generate timetable","generate");
        addNav(nav,"▤   Weekly timetable","schedule"); addNav(nav,"⚑   Unscheduled & warnings","issues"); addNav(nav,"⇄   Alternative timetables","alternatives"); addNav(nav,"✎   Edit assignment","edit");
        addNav(nav,"✉   Classroom request","request"); addNav(nav,"⇩   Export files","export");
        nav.add(Box.createVerticalGlue()); JLabel foot=new JLabel("JAVA 17+  ·  SWING DESKTOP"); foot.setForeground(new Color(131,150,181)); foot.setFont(new Font("SansSerif",Font.PLAIN,9)); nav.add(foot); return nav;
    }
    private void addNav(JPanel nav,String label,String key) {
        JButton b=new JButton(label); b.setAlignmentX(Component.LEFT_ALIGNMENT); b.setMaximumSize(new Dimension(205,43)); b.setPreferredSize(new Dimension(205,43));
        flat(b); b.setHorizontalAlignment(SwingConstants.LEFT); b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addMouseListener(new java.awt.event.MouseAdapter(){
            public void mouseEntered(java.awt.event.MouseEvent e){ if(!key.equals(activeScreen)) b.setBackground(NAV_HOVER); }
            public void mouseExited(java.awt.event.MouseEvent e){ styleNav(b,key.equals(activeScreen)); }
        });
        navButtons.put(key,b); styleNav(b,false);
        b.addActionListener(e->showScreen(key)); nav.add(b); nav.add(Box.createVerticalStrut(5));
    }
    /** Active item: blue background, bold white text and a light left accent; others: navy background with light text. */
    private void styleNav(JButton b,boolean active) {
        b.setBackground(active?BLUE:NAVY); b.setForeground(active?WHITE:NAV_TEXT);
        b.setFont(new Font("SansSerif",active?Font.BOLD:Font.PLAIN,13));
        b.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0,4,0,0,active?new Color(147,197,253):NAVY),new EmptyBorder(0,10,0,8)));
    }
    /** The Windows look and feel ignores button background colors; the basic UI paints them as set. */
    private static void flat(AbstractButton b) { b.setUI(new javax.swing.plaf.basic.BasicButtonUI()); b.setOpaque(true); b.setContentAreaFilled(true); b.setFocusPainted(false); b.setRolloverEnabled(true); }
    private JPanel buildMain() {
        JPanel root=new JPanel(new BorderLayout()); root.setBackground(BG);
        JPanel top=new JPanel(new BorderLayout()); top.setBackground(WHITE); top.setBorder(new EmptyBorder(17,28,17,28));
        JLabel title=new JLabel("Department Course Timetable Management"); title.setFont(new Font("SansSerif",Font.BOLD,19)); title.setForeground(INK); top.add(title,BorderLayout.WEST);
        JLabel tag=new JLabel("ACADEMIC PLANNING WORKSPACE"); tag.setForeground(MUTED); tag.setFont(new Font("SansSerif",Font.BOLD,9)); top.add(tag,BorderLayout.EAST); root.add(top,BorderLayout.NORTH);
        content.setBackground(BG); content.setBorder(new EmptyBorder(25,28,18,28));
        content.add(buildDashboard(),"dashboard"); content.add(buildLoad(),"load"); content.add(buildGenerate(),"generate"); content.add(buildSchedule(),"schedule"); content.add(buildIssues(),"issues"); content.add(buildAlternatives(),"alternatives"); content.add(buildEdit(),"edit"); content.add(buildRequest(),"request"); content.add(buildExport(),"export");
        root.add(content,BorderLayout.CENTER); JPanel bottom=new JPanel(new BorderLayout()); bottom.setBackground(WHITE); bottom.setBorder(new EmptyBorder(9,22,9,22)); status.setForeground(MUTED); status.setFont(new Font("SansSerif",Font.PLAIN,11)); bottom.add(status,BorderLayout.WEST); root.add(bottom,BorderLayout.SOUTH); return root;
    }
    private JPanel page(String title,String subtitle) { JPanel p=new JPanel(new BorderLayout(0,18)); p.setBackground(BG); JLabel h=new JLabel(title); h.setFont(new Font("SansSerif",Font.BOLD,25)); h.setForeground(INK); JLabel s=new JLabel(subtitle); s.setFont(new Font("SansSerif",Font.PLAIN,12)); s.setForeground(MUTED); JPanel head=new JPanel(new GridLayout(2,1,0,4)); head.setOpaque(false); head.add(h); head.add(s); p.add(head,BorderLayout.NORTH); return p; }
    private JPanel buildDashboard() {
        JPanel p=page("Good morning, Coordinator","Your department scheduling workspace at a glance."); JPanel body=new JPanel(new BorderLayout(0,18)); body.setOpaque(false);
        JPanel metrics=new JPanel(new GridLayout(1,4,14,0)); metrics.setOpaque(false); metrics.add(metric("COURSES",coursesValue,"Loaded from courses.csv",new Color(49,101,232))); metrics.add(metric("ROOMS",roomsValue,"Available inventory",new Color(16,153,129))); metrics.add(metric("SCHEDULED",scheduledValue,"Valid assignments",new Color(120,92,220))); metrics.add(metric("UNSCHEDULED",unscheduledValue,"Require attention",new Color(224,145,50)));
        JPanel actions=panelCard(); actions.setLayout(new BorderLayout(0,12)); JLabel at=new JLabel("Quick actions"); at.setFont(new Font("SansSerif",Font.BOLD,16)); actions.add(at,BorderLayout.NORTH);
        JPanel buttons=new JPanel(new GridLayout(1,3,12,0)); buttons.setOpaque(false); buttons.add(actionCard("01","Load source files","Import courses, instructors, rooms and requests.","load")); buttons.add(actionCard("02","Generate timetable","Run the backtracking scheduling engine.","generate")); buttons.add(actionCard("03","Review schedule","Explore sessions and unresolved conflicts.","schedule")); actions.add(buttons,BorderLayout.CENTER);
        JPanel recent=panelCard(); recent.setLayout(new BorderLayout()); JLabel rt=new JLabel("Activity & system messages"); rt.setFont(new Font("SansSerif",Font.BOLD,15)); recent.add(rt,BorderLayout.NORTH); logArea.setEditable(false); logArea.setFont(new Font(Font.MONOSPACED,Font.PLAIN,11)); logArea.setForeground(new Color(66,78,98)); logArea.setBackground(new Color(249,250,252)); logArea.setBorder(new EmptyBorder(12,12,12,12)); recent.add(new JScrollPane(logArea),BorderLayout.CENTER);
        body.add(metrics,BorderLayout.NORTH); JPanel lower=new JPanel(new GridLayout(2,1,0,14)); lower.setOpaque(false); lower.add(actions); lower.add(recent); body.add(lower,BorderLayout.CENTER); p.add(body,BorderLayout.CENTER); return p;
    }
    private JPanel metric(String label,JLabel value,String hint,Color accent) { JPanel c=panelCard(); c.setLayout(new BoxLayout(c,BoxLayout.Y_AXIS)); JLabel l=new JLabel(label); l.setForeground(MUTED); l.setFont(new Font("SansSerif",Font.BOLD,10)); value.setForeground(INK); value.setFont(new Font("SansSerif",Font.BOLD,29)); JLabel h=new JLabel(hint); h.setForeground(MUTED); h.setFont(new Font("SansSerif",Font.PLAIN,10)); c.add(l); c.add(Box.createVerticalStrut(10)); c.add(value); c.add(Box.createVerticalStrut(5)); c.add(h); c.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(3,0,0,0,accent),new EmptyBorder(16,17,15,17))); return c; }
    private JPanel actionCard(String n,String title,String desc,String target) { JPanel c=panelCard(); c.setLayout(new BoxLayout(c,BoxLayout.Y_AXIS)); JLabel no=new JLabel(n); no.setForeground(BLUE); no.setFont(new Font("SansSerif",Font.BOLD,11)); JLabel t=new JLabel(title); t.setForeground(INK); t.setFont(new Font("SansSerif",Font.BOLD,14)); JLabel d=new JLabel("<html><div style='width:190px'>"+desc+"</div></html>"); d.setForeground(MUTED); d.setFont(new Font("SansSerif",Font.PLAIN,11)); JButton b=button("Open →"); b.addActionListener(e->showScreen(target)); c.add(no); c.add(Box.createVerticalStrut(8)); c.add(t); c.add(Box.createVerticalStrut(6)); c.add(d); c.add(Box.createVerticalGlue()); c.add(b); return c; }
    private JPanel buildLoad() { JPanel p=page("Load input data","Import the four UTF-8 source files from the project's data folder."); JPanel c=panelCard(); c.setLayout(new BoxLayout(c,BoxLayout.Y_AXIS)); c.add(fileRow("courses.csv","Course curriculum, year, instructor, hours and capacity")); c.add(fileRow("instructors.txt","Instructor identity, availability and preferred times")); c.add(fileRow("rooms.csv","Room type, capacity and unavailable periods")); c.add(fileRow("constraints.txt","Mandatory and preferred scheduling requests")); c.add(Box.createVerticalStrut(20)); JButton b=button("Load data from ./data"); b.addActionListener(e->loadData()); c.add(b); p.add(c,BorderLayout.CENTER); return p; }
    private JPanel fileRow(String name,String desc) { JPanel r=new JPanel(new BorderLayout()); r.setOpaque(false); r.setBorder(new EmptyBorder(13,0,13,0)); JLabel n=new JLabel("▤  "+name); n.setFont(new Font("SansSerif",Font.BOLD,13)); JLabel d=new JLabel(desc); d.setFont(new Font("SansSerif",Font.PLAIN,11)); d.setForeground(MUTED); JPanel t=new JPanel(new GridLayout(2,1,0,4)); t.setOpaque(false); t.add(n); t.add(d); r.add(t,BorderLayout.CENTER); r.setBorder(BorderFactory.createMatteBorder(0,0,1,0,new Color(232,236,243))); return r; }
    private JPanel buildGenerate() { JPanel p=page("Generate timetable","Create a weekly timetable while enforcing all mandatory hard constraints."); JPanel c=panelCard(); c.setLayout(new BoxLayout(c,BoxLayout.Y_AXIS)); JLabel a=new JLabel("Scheduling strategy"); a.setFont(new Font("SansSerif",Font.BOLD,16)); c.add(a); c.add(Box.createVerticalStrut(10)); c.add(note("1  Fixed-time sessions are processed first, then the largest classes (course code, theory before lab)."));
        c.add(note("2  Candidate times are ordered by soft-constraint preferences; rooms by preference, then best-fit capacity."));
        c.add(note("3  Backtracking: if a session has no valid option, earlier sessions are moved instead of giving up."));
        c.add(note("4  Forward checking cuts dead ends early; a node limit keeps the result fast and deterministic."));
        c.add(note("5  Every unplaced session gets a root cause; other valid timetables are listed under Alternative timetables."));
        c.add(Box.createVerticalStrut(18)); JButton run=button("✦  Generate weekly timetable"); run.addActionListener(e->generate()); c.add(run); p.add(c,BorderLayout.CENTER); return p; }
    private JLabel note(String text) { JLabel l=new JLabel("•  "+text); l.setFont(new Font("SansSerif",Font.PLAIN,13)); l.setForeground(new Color(71,84,105)); l.setBorder(new EmptyBorder(8,4,8,4)); return l; }
    private JPanel buildSchedule() { JPanel p=page("Weekly timetable","Browse the Monday–Friday calendar or select a session from the detailed list."); JPanel body=new JPanel(new BorderLayout(0,12)); body.setOpaque(false); JPanel tools=new JPanel(new FlowLayout(FlowLayout.LEFT,0,0)); tools.setOpaque(false); yearFilter.addActionListener(e->refreshSchedule()); tools.add(new JLabel("  Filter: ")); tools.add(yearFilter); JButton all=button("Show all years"); all.addActionListener(e->{yearFilter.setSelectedIndex(-1);refreshSchedule();}); tools.add(all); tools.add(Box.createHorizontalStrut(18)); JButton edit=button("Edit selected"); edit.addActionListener(e->editSelected()); tools.add(edit); tools.add(Box.createHorizontalStrut(8)); JButton remove=button("Remove selected"); remove.addActionListener(e->removeSelected()); tools.add(remove); tools.add(Box.createHorizontalStrut(8)); JButton moves=button("Valid moves for selected"); moves.addActionListener(e->showValidMoves()); tools.add(moves); body.add(tools,BorderLayout.NORTH); styleTable(scheduleTable); styleTable(calendarTable); calendarTable.setRowHeight(66); calendarTable.getColumnModel().getColumn(0).setPreferredWidth(82); for(int i=1;i<6;i++) calendarTable.getColumnModel().getColumn(i).setPreferredWidth(190); calendarTable.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS); JTabbedPane tabs=new JTabbedPane(); tabs.addTab("Weekly calendar",new JScrollPane(calendarTable)); tabs.addTab("Session list · select to edit",new JScrollPane(scheduleTable)); body.add(tabs,BorderLayout.CENTER); p.add(body,BorderLayout.CENTER); return p; }
    private JPanel buildIssues() { JPanel p=page("Unscheduled sessions & warnings","Understand why a session could not be placed and what needs attention.");
        styleTable(issueTable); styleTable(warningTable); issueTable.getColumnModel().getColumn(0).setPreferredWidth(90); issueTable.getColumnModel().getColumn(1).setPreferredWidth(40); issueTable.getColumnModel().getColumn(2).setPreferredWidth(100); issueTable.getColumnModel().getColumn(3).setPreferredWidth(620);
        JPanel top=new JPanel(new BorderLayout(0,8)); top.setOpaque(false);
        whyArea.setEditable(false); whyArea.setLineWrap(true); whyArea.setWrapStyleWord(true); whyArea.setFont(new Font(Font.MONOSPACED,Font.PLAIN,11)); whyArea.setBorder(new EmptyBorder(8,10,8,10)); whyArea.setText("Select a session above to see why it could not be placed and what would help.");
        issueTable.getSelectionModel().addListSelectionListener(e->showWhy());
        JSplitPane issueSplit=new JSplitPane(JSplitPane.VERTICAL_SPLIT,new JScrollPane(issueTable),new JScrollPane(whyArea)); issueSplit.setResizeWeight(0.55); issueSplit.setBorder(null);
        top.add(issueSplit,BorderLayout.CENTER);
        JPanel tools=new JPanel(new FlowLayout(FlowLayout.LEFT,0,0)); tools.setOpaque(false); JButton assign=button("Assign selected session manually"); assign.addActionListener(e->assignSelectedUnscheduled()); tools.add(assign); tools.add(Box.createHorizontalStrut(8)); JButton req=button("Classroom request for NO_ROOM"); req.addActionListener(e->createRequest()); tools.add(req);
        JLabel hint=new JLabel("   NO_ROOM → classroom request · CONSTRAINT → coordinator must change the request or input data · REMOVED → removed manually"); hint.setForeground(MUTED); hint.setFont(new Font("SansSerif",Font.PLAIN,11)); tools.add(hint); top.add(tools,BorderLayout.SOUTH);
        JSplitPane split=new JSplitPane(JSplitPane.VERTICAL_SPLIT,top,new JScrollPane(warningTable)); split.setResizeWeight(0.6); split.setBorder(null); p.add(split,BorderLayout.CENTER); return p; }
    private JPanel buildEdit() { JPanel p=page("Edit timetable assignment","Move or remove an assignment. Hard constraints are checked before changes are applied."); JPanel c=panelCard(); c.setLayout(new BoxLayout(c,BoxLayout.Y_AXIS)); c.add(note("Select a scheduled session in Weekly timetable → Session list (or an unscheduled one in Unscheduled & warnings), then use a button below.")); JButton edit=button("Edit selected session"); edit.addActionListener(e->editSelected()); JButton remove=button("Remove selected assignment"); remove.addActionListener(e->removeSelected()); JButton assign=button("Assign selected unscheduled session"); assign.addActionListener(e->assignSelectedUnscheduled()); c.add(edit); c.add(Box.createVerticalStrut(10)); c.add(remove); c.add(Box.createVerticalStrut(10)); c.add(assign); p.add(c,BorderLayout.CENTER); return p; }
    private JPanel buildRequest() { JPanel p=page("Classroom request","Prepare a formal email draft for sessions classified as NO ROOM."); JPanel c=panelCard(); c.setLayout(new BoxLayout(c,BoxLayout.Y_AXIS)); JButton create=button("Create classroom request draft"); create.addActionListener(e->createRequest()); c.add(note("Only NO ROOM sessions are eligible. No email is sent by the application.")); c.add(create); p.add(c,BorderLayout.CENTER); return p; }
    private JPanel buildExport() { JPanel p=page("Export timetable","Save the full weekly timetable, session list, unscheduled sessions and warnings."); JPanel c=panelCard(); c.setLayout(new BoxLayout(c,BoxLayout.Y_AXIS)); c.add(note("The application creates the output folder if it does not exist.")); c.add(note("timetable.txt — year-group views, all sessions, unscheduled sessions and warnings.")); c.add(note("timetable.csv — all scheduled sessions in structured form.")); JButton save=button("⇩  Save timetable files"); save.addActionListener(e->saveFiles()); c.add(Box.createVerticalStrut(18)); c.add(save); p.add(c,BorderLayout.CENTER); return p; }
    private JPanel panelCard() { JPanel p=new JPanel(); p.setBackground(WHITE); p.setBorder(new EmptyBorder(20,22,20,22)); return p; }
    private JButton button(String text) { JButton b=new JButton(text); flat(b); b.setBackground(BLUE); b.setForeground(WHITE); b.setBorder(new EmptyBorder(11,17,11,17)); b.setFont(new Font("SansSerif",Font.BOLD,12)); b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addMouseListener(new java.awt.event.MouseAdapter(){ public void mouseEntered(java.awt.event.MouseEvent e){ b.setBackground(BLUE_HOVER); } public void mouseExited(java.awt.event.MouseEvent e){ b.setBackground(BLUE); } }); return b; }
    private void styleTable(JTable t) { t.setRowHeight(34); t.setFont(new Font("SansSerif",Font.PLAIN,12)); t.getTableHeader().setFont(new Font("SansSerif",Font.BOLD,11)); t.getTableHeader().setBackground(new Color(238,242,248)); t.setGridColor(new Color(235,238,244)); t.setSelectionBackground(new Color(224,234,255)); t.setFillsViewportHeight(true); }
    private void showScreen(String key) { activeScreen=key; navButtons.forEach((k,b)->styleNav(b,k.equals(key))); cards.show(content,key); if(key.equals("schedule")) refreshSchedule(); if(key.equals("issues")) refreshIssues(); if(key.equals("alternatives")) refreshAlternatives(); }
    private void loadData() { DataLoader.LoadSummary r=loader.loadAll(dataDir,store); timetable.clear(); scheduler=new Scheduler(store,timetable); report=new SchedulingReport(); report.warnings.addAll(r.warnings()); refreshDashboard(); refreshSchedule(); refreshIssues(); refreshAlternatives();
        String msg="Loaded courses: "+r.courses()+" · instructors: "+r.instructors()+" · rooms: "+r.rooms()+" · requests: "+r.requests()+"\nWarnings: "+r.warnings().size();
        if(!r.warnings().isEmpty()) msg+="\n  "+String.join("\n  ",r.warnings());
        if(!r.errors().isEmpty()) msg+="\nErrors:\n"+String.join("\n",r.errors()); log(msg); status.setText("Data loaded · "+r.warnings().size()+" warning(s)"); JOptionPane.showMessageDialog(this,msg,"Input processing",r.errors().isEmpty()?JOptionPane.INFORMATION_MESSAGE:JOptionPane.WARNING_MESSAGE); }
    private void generate() { if(!store.isReady()) { JOptionPane.showMessageDialog(this,"Load valid courses, instructors and rooms first.","Data required",JOptionPane.WARNING_MESSAGE); return; }
        scheduler=new Scheduler(store,timetable); report=scheduler.generate(); refreshDashboard(); refreshSchedule(); refreshIssues(); log(String.join("\n",report.log)); status.setText("Generation complete · "+timetable.all().size()+" scheduled · "+report.problems.size()+" unscheduled"); refreshAlternatives(); JOptionPane.showMessageDialog(this,report.log.isEmpty()?"No result":report.log.get(report.log.size()-1)+"\n\n"+scheduler.alternativesSummary(),"Scheduling complete",JOptionPane.INFORMATION_MESSAGE); }
    private void refreshDashboard() { coursesValue.setText(String.valueOf(store.courses.size())); roomsValue.setText(String.valueOf(store.rooms.size())); scheduledValue.setText(String.valueOf(timetable.all().size())); unscheduledValue.setText(String.valueOf(report.problems.size())); }
    private void refreshSchedule() { scheduleModel.setRowCount(0); calendarModel.setRowCount(0); int selected=yearFilter.getSelectedIndex()+1;
        // Cells are collected first: with "Show all years" several year groups can share the same hour.
        List<List<List<String>>> cells=new ArrayList<>(); for(int h=0;h<8;h++) { List<List<String>> row=new ArrayList<>(); for(int d=0;d<5;d++) row.add(new ArrayList<>()); cells.add(row); }
        List<Assignment> shown=timetable.all().stream().filter(a->yearFilter.getSelectedIndex()<0||a.session.course.year==selected).sorted(Comparator.comparingInt((Assignment a)->a.session.course.year).thenComparing(a->a.slot.day()).thenComparingInt(a->a.slot.startHour())).toList();
        for(Assignment a:shown) { scheduleModel.addRow(new Object[]{a.session.id(),a.session.course.title,a.session.course.year,a.slot.day().name(),TimeSlot.fmt(a.slot.startHour())+"–"+TimeSlot.fmt(a.slot.endHour()),a.room.id,printer.instructorName(a.session.course)});
            int col=a.slot.day().getValue()-1, row=a.slot.startHour()-9;
            if(row>=0&&row<8&&col>=0&&col<5) { cells.get(row).get(col).add("<b>"+a.session.id()+"</b> · "+a.room.id+(selected==0?" <span style='color:#64748b'>(Y"+a.session.course.year+")</span>":"")+"<br>"+a.session.course.title+"<br><span style='color:#64748b'>"+TimeSlot.fmt(a.slot.startHour())+"–"+TimeSlot.fmt(a.slot.endHour())+"</span>");
                for(int h=1;h<a.slot.duration()&&row+h<8;h++) cells.get(row+h).get(col).add("<span style='color:#64748b'>↳ "+a.session.id()+" (cont.)</span>"); } }
        int maxLines=1; for(int h=0;h<8;h++) { Object[] r=new Object[6]; r[0]=TimeSlot.fmt(9+h); for(int d=0;d<5;d++) { List<String> c=cells.get(h).get(d); maxLines=Math.max(maxLines,c.size()); r[d+1]=c.isEmpty()?"":"<html>"+String.join("<hr>",c)+"</html>"; } calendarModel.addRow(r); }
        calendarTable.setRowHeight(Math.max(66,maxLines*58)); }
    private void refreshIssues() { issueModel.setRowCount(0); for(SchedulingProblem p:report.problems) issueModel.addRow(new Object[]{p.session.id(),p.session.course.year,p.type,p.reason});
        warningModel.setRowCount(0); for(String w:report.warnings) warningModel.addRow(new Object[]{w}); if(report.warnings.isEmpty()) warningModel.addRow(new Object[]{"No warnings."}); }
    private void log(String text) { logArea.append("\n"+text+"\n"); logArea.setCaretPosition(logArea.getDocument().getLength()); }
    private Assignment selectedAssignment() { int row=scheduleTable.getSelectedRow(); if(row<0) return null; String id=String.valueOf(scheduleModel.getValueAt(row,0)); return timetable.find(id); }
    private void editSelected() { Assignment current=selectedAssignment(); if(current==null) { JOptionPane.showMessageDialog(this,"Select a session in Weekly timetable first."); return; }
        JComboBox<String> day=new JComboBox<>(new String[]{"MON","TUE","WED","THU","FRI"}); day.setSelectedItem(current.slot.day().name().substring(0,3)); JSpinner start=new JSpinner(new SpinnerNumberModel(current.slot.startHour(),9,17-current.slot.duration(),1)); JComboBox<Room> room=new JComboBox<>(store.rooms.values().stream().filter(r->r.isSuitableFor(current.session)).toArray(Room[]::new)); room.setRenderer(roomRenderer()); room.setSelectedItem(current.room);
        JPanel form=new JPanel(new GridLayout(3,2,8,8)); form.add(new JLabel("Day"));form.add(day);form.add(new JLabel("Start hour"));form.add(start);form.add(new JLabel("Room"));form.add(room);
        if(JOptionPane.showConfirmDialog(this,form,"Edit "+current.session.id(),JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
        TimeSlot proposed=new TimeSlot(TimeSlot.parseDay(String.valueOf(day.getSelectedItem())),(Integer)start.getValue(),current.slot.duration()); Room selected=(Room)room.getSelectedItem(); TimetableEditor editor=new TimetableEditor(store,timetable); TimetableEditor.Validation v=editor.validateChange(current,proposed,selected);
        if(!v.accepted()){JOptionPane.showMessageDialog(this,String.join("\n",v.hard().stream().map(Object::toString).toList())+"\n\nModification REJECTED. The current assignment is kept."+movesHint(current),"Change rejected",JOptionPane.ERROR_MESSAGE);return;}
        boolean accept=v.soft().isEmpty()||JOptionPane.showConfirmDialog(this,"All hard constraints satisfied.\n"+String.join("\n",v.soft())+"\nApply the change anyway?","Soft-constraint warning",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION;
        if(accept){editor.applyChange(current,proposed,selected,true);v.soft().forEach(w->report.warnings.add(current.session.id()+" · "+w));refreshDashboard();refreshSchedule();refreshIssues();log("Manual edit: "+current.session.id()+" → "+proposed+" · "+selected.id);}
    }
    private void assignSelectedUnscheduled() {
        int row=issueTable.getSelectedRow();
        if(row<0) { JOptionPane.showMessageDialog(this,"Select a session in the upper table of Unscheduled & warnings first."); return; }
        String id=String.valueOf(issueModel.getValueAt(row,0));
        SchedulingProblem problem=report.find(id);
        if(problem==null) { JOptionPane.showMessageDialog(this,"Select an unscheduled session."); return; }
        Room[] candidates=store.rooms.values().stream().filter(r->r.isSuitableFor(problem.session)).toArray(Room[]::new);
        if(candidates.length==0) { JOptionPane.showMessageDialog(this,"No room has the required type ("+problem.session.requiredRoomType+") and capacity (>= "+problem.session.course.students+").\nUse Classroom request instead."); return; }
        JComboBox<String> day=new JComboBox<>(new String[]{"MON","TUE","WED","THU","FRI"});
        JSpinner start=new JSpinner(new SpinnerNumberModel(9,9,17-problem.session.duration,1));
        JComboBox<Room> room=new JComboBox<>(candidates); room.setRenderer(roomRenderer());
        JPanel form=new JPanel(new GridLayout(3,2,8,8)); form.add(new JLabel("Day"));form.add(day);form.add(new JLabel("Start hour"));form.add(start);form.add(new JLabel("Room"));form.add(room);
        if(JOptionPane.showConfirmDialog(this,form,"Assign "+id,JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
        TimeSlot slot=new TimeSlot(TimeSlot.parseDay(String.valueOf(day.getSelectedItem())),(Integer)start.getValue(),problem.session.duration);
        Room selected=(Room)room.getSelectedItem(); TimetableEditor editor=new TimetableEditor(store,timetable);
        TimetableEditor.Validation v=editor.validateAssignment(problem.session,slot,selected);
        if(!v.accepted()) { JOptionPane.showMessageDialog(this,String.join("\n",v.hard().stream().map(Object::toString).toList())+"\n\nAssignment REJECTED.","Assignment rejected",JOptionPane.ERROR_MESSAGE); return; }
        if(!v.soft().isEmpty()&&JOptionPane.showConfirmDialog(this,"All hard constraints satisfied.\n"+String.join("\n",v.soft())+"\nAssign anyway?","Soft-constraint warning",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
        editor.assignUnscheduled(problem,slot,selected,true,report); v.soft().forEach(w->report.warnings.add(id+" · "+w)); refreshDashboard(); refreshSchedule(); refreshIssues(); log("Manually assigned "+id+" to "+slot+" · "+selected.id);
    }
    private DefaultListCellRenderer roomRenderer() { return new DefaultListCellRenderer(){public Component getListCellRendererComponent(JList<?>l,Object v,int i,boolean s,boolean f){super.getListCellRendererComponent(l,v,i,s,f); if(v instanceof Room r)setText(r.id+" · "+r.type+" · cap "+r.capacity);return this;}}; }
    private void removeSelected() { Assignment a=selectedAssignment(); if(a==null){JOptionPane.showMessageDialog(this,"Select a session in Weekly timetable → Session list first.");return;} if(JOptionPane.showConfirmDialog(this,"Remove "+a.session.id()+" from the timetable?\nIt will be listed under Unscheduled & warnings (REMOVED) and can be assigned again.","Confirm removal",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION){new TimetableEditor(store,timetable).removeAssignment(a,report);refreshDashboard();refreshSchedule();refreshIssues();log("Removed assignment: "+a.session.id());} }
    private void createRequest() { if(report.byType(ProblemType.NO_ROOM).isEmpty()){JOptionPane.showMessageDialog(this,"There are no NO ROOM sessions.");return;} List<SchedulingProblem> ps=report.byType(ProblemType.NO_ROOM); SchedulingProblem p=(SchedulingProblem)JOptionPane.showInputDialog(this,"Choose a session:","Classroom request",JOptionPane.QUESTION_MESSAGE,null,ps.toArray(),ps.get(0)); if(p==null)return;
        TimeSlot suggestion=scheduler==null?null:scheduler.suggestSlot(p.session); String draft=emailGenerator.generateDraft(p,suggestion); JTextArea area=new JTextArea(draft,17,58); area.setFont(new Font(Font.MONOSPACED,Font.PLAIN,12)); if(JOptionPane.showConfirmDialog(this,new JScrollPane(area),"Review email draft",JOptionPane.OK_CANCEL_OPTION)==JOptionPane.OK_OPTION) try {Path file=emailGenerator.saveDraft(p,area.getText(),outputDir);log("Saved classroom request: "+file);JOptionPane.showMessageDialog(this,"Draft saved to "+file);}catch(IOException ex){showError(ex);} }
    private void saveFiles() { try {printer.save(timetable,report,outputDir);status.setText("Saved to "+outputDir);log("Saved timetable.txt and timetable.csv to "+outputDir);JOptionPane.showMessageDialog(this,"Files saved to "+outputDir);}catch(IOException ex){showError(ex);} }
    private JPanel buildAlternatives() {
        JPanel p=page("Alternative timetables","Other weekly timetables that also satisfy every hard constraint, best soft score first.");
        JPanel body=new JPanel(new BorderLayout(0,12)); body.setOpaque(false);
        alternativesSummary.setFont(new Font("SansSerif",Font.PLAIN,13)); alternativesSummary.setForeground(INK);
        body.add(alternativesSummary,BorderLayout.NORTH);
        styleTable(alternativeTable);
        alternativeTable.getColumnModel().getColumn(0).setPreferredWidth(30); alternativeTable.getColumnModel().getColumn(1).setPreferredWidth(90);
        alternativeTable.getColumnModel().getColumn(2).setPreferredWidth(100); alternativeTable.getColumnModel().getColumn(3).setPreferredWidth(760);
        body.add(new JScrollPane(alternativeTable),BorderLayout.CENTER);
        JPanel tools=new JPanel(new FlowLayout(FlowLayout.LEFT,0,0)); tools.setOpaque(false);
        JButton preview=button("Preview selected alternative"); preview.addActionListener(e->previewAlternative()); tools.add(preview);
        tools.add(Box.createHorizontalStrut(8));
        JButton apply=button("Apply selected alternative"); apply.addActionListener(e->applyAlternative()); tools.add(apply);
        JLabel hint=new JLabel("   The timetable you replace stays in this list, so you can switch back."); hint.setForeground(MUTED); hint.setFont(new Font("SansSerif",Font.PLAIN,11)); tools.add(hint);
        body.add(tools,BorderLayout.SOUTH);
        p.add(body,BorderLayout.CENTER); return p;
    }
    private void refreshAlternatives() {
        alternativeModel.setRowCount(0);
        if(scheduler==null) { alternativesSummary.setText("Generate a timetable first."); return; }
        List<AlternativeTimetable> alts=scheduler.alternatives();
        for(AlternativeTimetable a:alts) a.compareWith(timetable.all());
        alternativesSummary.setText("<html><div style='width:820px'>"+scheduler.alternativesSummary()+"</div></html>");
        for(int i=0;i<alts.size();i++) { AlternativeTimetable a=alts.get(i);
            alternativeModel.addRow(new Object[]{i+1,a.softScore(),a.differences.size(),a.differences.isEmpty()?"Same as the current timetable":String.join("  ·  ",a.differences)}); }
    }
    private AlternativeTimetable selectedAlternative() {
        int row=alternativeTable.getSelectedRow();
        if(scheduler==null||row<0||row>=scheduler.alternatives().size()) { JOptionPane.showMessageDialog(this,"Select an alternative in the list first."); return null; }
        return scheduler.alternatives().get(row);
    }
    private void previewAlternative() {
        AlternativeTimetable a=selectedAlternative(); if(a==null) return;
        Timetable t=new Timetable(); a.assignments.forEach(t::add);
        StringBuilder b=new StringBuilder("CHANGES COMPARED WITH THE CURRENT TIMETABLE\n");
        if(a.differences.isEmpty()) b.append("  (none)\n"); a.differences.forEach(d->b.append("  ").append(d).append('\n'));
        b.append("\nSOFT WARNINGS (").append(a.softScore()).append(")\n"); if(a.softWarnings.isEmpty()) b.append("  (none)\n"); a.softWarnings.forEach(w->b.append("  ").append(w).append('\n'));
        b.append('\n').append(printer.allSessions(t));
        JTextArea area=new JTextArea(b.toString(),24,96); area.setEditable(false); area.setFont(new Font(Font.MONOSPACED,Font.PLAIN,12));
        JOptionPane.showMessageDialog(this,new JScrollPane(area),"Alternative timetable",JOptionPane.PLAIN_MESSAGE);
    }
    private void applyAlternative() {
        AlternativeTimetable a=selectedAlternative(); if(a==null) return;
        if(JOptionPane.showConfirmDialog(this,"Replace the current timetable with this alternative?\n"+a.differences.size()+" session(s) move, "+a.softScore()+" soft warning(s).\nThe current timetable stays in the list.","Apply alternative",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION) return;
        scheduler.applyAlternative(a);
        refreshDashboard(); refreshSchedule(); refreshIssues(); refreshAlternatives();
        log(report.log.get(report.log.size()-1)); status.setText("Alternative applied · "+timetable.all().size()+" scheduled · "+report.problems.size()+" unscheduled");
    }
    private void showWhy() {
        int row=issueTable.getSelectedRow();
        if(row<0) { whyArea.setText("Select a session above to see why it could not be placed and what would help."); return; }
        SchedulingProblem p=report.find(String.valueOf(issueModel.getValueAt(row,0)));
        whyArea.setText(p==null?"":p.explanation()); whyArea.setCaretPosition(0);
    }
    private void showValidMoves() {
        Assignment a=selectedAssignment();
        if(a==null) { JOptionPane.showMessageDialog(this,"Select a session in Weekly timetable → Session list first."); return; }
        if(scheduler==null) scheduler=new Scheduler(store,timetable);
        List<Scheduler.Move> moves=scheduler.validMoves(a);
        StringBuilder b=new StringBuilder(a.session.id()+" is now at "+a.slot+" · "+a.room.id+".\n");
        if(moves.isEmpty()) b.append("\nNo other time or room satisfies every hard constraint.");
        else { b.append("\n").append(moves.size()).append(" valid move(s), fewest soft warnings first:\n");
            moves.stream().limit(15).forEach(m->b.append("  ").append(m).append('\n'));
            if(moves.size()>15) b.append("  … and ").append(moves.size()-15).append(" more\n"); }
        JTextArea area=new JTextArea(b.toString(),18,80); area.setEditable(false); area.setFont(new Font(Font.MONOSPACED,Font.PLAIN,12));
        JOptionPane.showMessageDialog(this,new JScrollPane(area),"Valid moves",JOptionPane.INFORMATION_MESSAGE);
    }
    /** After a rejected edit: up to three moves that would be accepted instead. */
    private String movesHint(Assignment a) {
        if(scheduler==null) scheduler=new Scheduler(store,timetable);
        List<Scheduler.Move> moves=scheduler.validMoves(a);
        if(moves.isEmpty()) return "\n\nNo other time or room satisfies every hard constraint.";
        StringBuilder b=new StringBuilder("\n\nValid options instead ("+moves.size()+" in total, see Valid moves):");
        moves.stream().limit(3).forEach(m->b.append("\n  ").append(m));
        return b.toString();
    }
    private void showError(Exception ex) { JOptionPane.showMessageDialog(this,ex.getMessage(),"Operation failed",JOptionPane.ERROR_MESSAGE); }
}

package timetable;

import java.time.DayOfWeek;
import java.util.*;

/** NO_ROOM: lack of a suitable room (classroom request possible); CONSTRAINT: other hard constraints; REMOVED: removed manually by the coordinator. */
enum ProblemType { NO_ROOM, CONSTRAINT, REMOVED }

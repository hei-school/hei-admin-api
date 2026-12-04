package school.hei.haapi.service.timetable;

import java.time.LocalDate;
import java.time.LocalTime;
import school.hei.haapi.endpoint.rest.model.EventType;
import school.hei.haapi.model.Event.RoomName;

/** A line of the timetable file, checked for its format but not yet against the database. */
public record TimetableRow(
    int line,
    LocalDate date,
    LocalTime beginTime,
    LocalTime endTime,
    EventType type,
    String promotionRef,
    String groupRef,
    RoomName room,
    String courseCode,
    String plannerRef,
    boolean online,
    String title) {}

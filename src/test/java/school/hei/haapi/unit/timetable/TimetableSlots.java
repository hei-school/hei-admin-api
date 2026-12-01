package school.hei.haapi.unit.timetable;

import static school.hei.haapi.endpoint.rest.model.EventType.COURSE;
import static school.hei.haapi.model.Event.PlaceName.IVANDRY;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import school.hei.haapi.model.Event.RoomName;
import school.hei.haapi.model.timetable.EventSnapshot;
import school.hei.haapi.model.timetable.EventSnapshot.SnapshotGroup;
import school.hei.haapi.service.timetable.TimetableConflicts;

/** Builds snapshots on Thursday 3 December 2026, Madagascar time. */
final class TimetableSlots {
  private TimetableSlots() {}

  static Instant thursdayAt(int hour) {
    return LocalDateTime.of(2026, 12, 3, hour, 0).atZone(TimetableConflicts.MADAGASCAR).toInstant();
  }

  static SnapshotGroup group(String ref) {
    return new SnapshotGroup("id-" + ref, ref);
  }

  static EventSnapshot slot(
      String eventId, int fromHour, int toHour, RoomName room, String... groupRefs) {
    return new EventSnapshot(
        eventId,
        Arrays.stream(groupRefs).map(TimetableSlots::group).toList(),
        thursdayAt(fromHour),
        thursdayAt(toHour),
        COURSE,
        room,
        IVANDRY,
        "course-prog1",
        "PROG1",
        "planner-1",
        "TCR21001",
        false,
        "Cours");
  }

  /** A line of a file: no event id, a single group. */
  static EventSnapshot line(int fromHour, int toHour, RoomName room, String groupRef) {
    return slot(null, fromHour, toHour, room, groupRef);
  }

  static List<String> ids(String... refs) {
    return Arrays.stream(refs).map(ref -> "id-" + ref).toList();
  }
}

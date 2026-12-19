package school.hei.haapi.unit.timetable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static school.hei.haapi.endpoint.rest.model.EventType.EXAM;
import static school.hei.haapi.endpoint.rest.model.TimetableChangeOperation.CREATE;
import static school.hei.haapi.endpoint.rest.model.TimetableChangeOperation.DELETE;
import static school.hei.haapi.endpoint.rest.model.TimetableChangeOperation.UPDATE;
import static school.hei.haapi.endpoint.rest.model.TimetableSkipReason.STARTED;
import static school.hei.haapi.model.Event.RoomName.ALGEBRE;
import static school.hei.haapi.model.Event.RoomName.NP;
import static school.hei.haapi.model.Event.RoomName.PI;
import static school.hei.haapi.unit.timetable.TimetableSlots.group;
import static school.hei.haapi.unit.timetable.TimetableSlots.ids;
import static school.hei.haapi.unit.timetable.TimetableSlots.line;
import static school.hei.haapi.unit.timetable.TimetableSlots.slot;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import school.hei.haapi.endpoint.rest.model.TimetableChangeOperation;
import school.hei.haapi.model.timetable.EventSnapshot;
import school.hei.haapi.model.timetable.PlannedChange;
import school.hei.haapi.service.timetable.TimetableDiff;

class TimetableDiffTest {
  private static final Set<String> SCOPE_K = Set.copyOf(ids("K1", "K2", "K3"));
  private final TimetableDiff subject = new TimetableDiff();

  @Test
  void identical_file_gives_no_change() {
    var result =
        subject.diff(
            List.of(line(8, 10, PI, "K1")), List.of(slot("event-1", 8, 10, PI, "K1")), SCOPE_K);

    assertTrue(result.changes().isEmpty());
    assertEquals(Set.of("event-1"), result.matchedEventIds());
  }

  @Test
  void moved_slot_is_deleted_then_created() {
    var result =
        subject.diff(
            List.of(line(10, 12, PI, "K1")), List.of(slot("event-1", 8, 10, PI, "K1")), SCOPE_K);

    assertEquals(List.of(DELETE, CREATE), operations(result));
    assertNull(result.changes().get(1).eventId());
  }

  @Test
  void changed_room_end_or_type_is_an_update_that_keeps_the_event() {
    var exam = line(8, 11, NP, "K1");
    var target =
        new EventSnapshot(
            null,
            exam.groups(),
            exam.beginDatetime(),
            exam.endDatetime(),
            EXAM,
            exam.room(),
            exam.place(),
            exam.courseId(),
            exam.courseCode(),
            exam.plannerId(),
            exam.plannerRef(),
            exam.online(),
            exam.title());

    var change =
        subject
            .diff(List.of(target), List.of(slot("event-1", 8, 10, PI, "K1")), SCOPE_K)
            .changes()
            .getFirst();

    assertEquals(UPDATE, change.operation());
    assertEquals("event-1", change.eventId());
    assertEquals("event-1", change.after().eventId());
    assertEquals(EXAM, change.after().type());
  }

  @Test
  void event_absent_from_the_file_is_deleted_whatever_its_type() {
    var result = subject.diff(List.of(), List.of(slot("exam-1", 8, 10, PI, "K2")), SCOPE_K);

    assertEquals(List.of(DELETE), operations(result));
  }

  @Test
  void multi_group_event_keeps_its_first_group_and_the_others_are_created() {
    var seminar = slot("seminar", 14, 16, ALGEBRE, "K1", "K2", "K3");

    var result =
        subject.diff(
            List.of(
                line(14, 16, ALGEBRE, "K1"),
                line(14, 16, ALGEBRE, "K2"),
                line(14, 16, ALGEBRE, "K3")),
            List.of(seminar),
            SCOPE_K);

    assertEquals(List.of(group("K1")), only(result, UPDATE).after().groups());
    assertEquals(2, count(result, CREATE));
  }

  @Test
  void groups_of_the_scope_leave_an_event_shared_with_another_promotion() {
    var seminar = slot("seminar", 14, 16, ALGEBRE, "K1", "N1");

    var result = subject.diff(List.of(line(14, 16, ALGEBRE, "K1")), List.of(seminar), SCOPE_K);

    assertEquals(List.of(group("N1")), only(result, UPDATE).after().groups());
    assertEquals(1, count(result, CREATE));
  }

  @Test
  void duplicate_events_of_a_slot_keep_the_smallest_id() {
    var result =
        subject.diff(
            List.of(line(8, 10, PI, "K1")),
            List.of(slot("event-b", 8, 10, PI, "K1"), slot("event-a", 8, 10, PI, "K1")),
            SCOPE_K);

    var change = only(result, DELETE);
    assertEquals("event-b", change.eventId());
    assertEquals(Set.of("event-a"), result.matchedEventIds());
  }

  @Test
  void fingerprint_ignores_order_and_skip_reasons() {
    var changes =
        subject
            .diff(
                List.of(line(8, 10, PI, "K1"), line(10, 12, PI, "K2")),
                List.of(slot("event-1", 14, 16, PI, "K3")),
                SCOPE_K)
            .changes();
    var skipped = changes.stream().map(change -> change.skipped(STARTED)).toList();

    assertEquals(TimetableDiff.fingerprint(changes), TimetableDiff.fingerprint(changes.reversed()));
    assertEquals(TimetableDiff.fingerprint(changes), TimetableDiff.fingerprint(skipped));
    assertNotEquals(
        TimetableDiff.fingerprint(changes), TimetableDiff.fingerprint(changes.subList(0, 1)));
  }

  private static List<TimetableChangeOperation> operations(TimetableDiff.Result result) {
    return result.changes().stream().map(PlannedChange::operation).toList();
  }

  private static PlannedChange only(
      TimetableDiff.Result result, TimetableChangeOperation operation) {
    var changes =
        result.changes().stream().filter(change -> change.operation() == operation).toList();
    assertEquals(1, changes.size());
    return changes.getFirst();
  }

  private static long count(TimetableDiff.Result result, TimetableChangeOperation operation) {
    return result.changes().stream().filter(change -> change.operation() == operation).count();
  }
}

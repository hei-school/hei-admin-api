package school.hei.haapi.unit.timetable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.GROUP_OVERLAP;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.ROOM_OVERLAP;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueSeverity.ERROR;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueSeverity.WARNING;
import static school.hei.haapi.model.Event.RoomName.ALGEBRE;
import static school.hei.haapi.model.Event.RoomName.B;
import static school.hei.haapi.model.Event.RoomName.PI;
import static school.hei.haapi.model.Event.RoomName.UNKNOWN;
import static school.hei.haapi.unit.timetable.TimetableSlots.slot;

import java.util.List;
import org.junit.jupiter.api.Test;
import school.hei.haapi.service.timetable.TimetableConflicts;

class TimetableConflictsTest {
  private final TimetableConflicts subject = new TimetableConflicts();

  @Test
  void two_groups_in_the_same_room_at_the_same_time_conflict() {
    var conflicts = subject.detect(List.of(slot("a", 8, 10, PI, "K1"), slot("b", 9, 11, PI, "K2")));

    assertEquals(1, conflicts.size());
    assertEquals(ROOM_OVERLAP, conflicts.getFirst().code());
  }

  @Test
  void back_to_back_slots_do_not_conflict() {
    assertTrue(
        subject.detect(List.of(slot("a", 8, 10, PI, "K1"), slot("b", 10, 12, PI, "K2"))).isEmpty());
  }

  @Test
  void algebre_and_unknown_rooms_are_shared() {
    assertTrue(
        subject
            .detect(
                List.of(
                    slot("a", 8, 10, ALGEBRE, "K1"),
                    slot("b", 9, 11, ALGEBRE, "N1"),
                    slot("c", 8, 10, UNKNOWN, "K2"),
                    slot("d", 8, 10, UNKNOWN, "N2")))
            .isEmpty());
  }

  @Test
  void a_group_cannot_be_in_two_places_even_in_algebre() {
    var conflicts =
        subject.detect(List.of(slot("a", 8, 10, ALGEBRE, "K1"), slot("b", 9, 10, PI, "K1")));

    assertEquals(GROUP_OVERLAP, conflicts.getFirst().code());
  }

  @Test
  void several_groups_in_a_room_that_is_not_shared_conflict() {
    var conflict = subject.detect(List.of(slot("seminar", 14, 16, B, "K1", "N1"))).getFirst();

    assertEquals(ROOM_OVERLAP, conflict.code());
    assertEquals(conflict.first(), conflict.second());
  }

  @Test
  void conflict_is_an_error_only_when_a_blocking_event_is_involved() {
    var conflict =
        subject.detect(List.of(slot("a", 8, 10, PI, "K1"), slot("b", 9, 11, PI, "N1"))).getFirst();

    var error = TimetableConflicts.toIssue(conflict, event -> event.eventId().equals("a"));
    var warning = TimetableConflicts.toIssue(conflict, event -> false);

    assertEquals(ERROR, error.severity());
    assertEquals(WARNING, warning.severity());
    assertEquals(List.of("a", "b"), error.eventIds());
    assertTrue(error.message().startsWith("La salle PI est occupée deux fois"));
  }

  @Test
  void provisional_ids_are_not_reported() {
    var conflict =
        subject
            .detect(
                List.of(
                    slot(TimetableConflicts.provisionalId(0), 8, 10, PI, "K1"),
                    slot("b", 9, 11, PI, "K1")))
            .getFirst();

    assertEquals(List.of("b"), TimetableConflicts.toIssue(conflict, event -> true).eventIds());
  }

  @Test
  void conflict_key_does_not_depend_on_the_order() {
    var forward = subject.detect(List.of(slot("a", 8, 10, PI, "K1"), slot("b", 8, 10, PI, "K2")));
    var backward = subject.detect(List.of(slot("b", 8, 10, PI, "K2"), slot("a", 8, 10, PI, "K1")));

    assertEquals(forward.getFirst().key(), backward.getFirst().key());
  }
}

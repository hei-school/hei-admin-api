package school.hei.haapi.service.timetable;

import static java.util.Comparator.comparing;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.GROUP_OVERLAP;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.ROOM_OVERLAP;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueSeverity.ERROR;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueSeverity.WARNING;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;
import school.hei.haapi.endpoint.rest.model.TimetableIssueCode;
import school.hei.haapi.model.timetable.EventSnapshot;
import school.hei.haapi.model.timetable.TimetableIssue;

/**
 * Finds overlaps: a group cannot be in two places at once, and a room hosts a single group at a
 * time, except ALGEBRE which is shared. A room is unknown for some old events: they only count for
 * the groups.
 */
@Component
public class TimetableConflicts {
  public static final ZoneId MADAGASCAR = ZoneId.of("Indian/Antananarivo");
  private static final DateTimeFormatter DAY =
      DateTimeFormatter.ofPattern("EEE dd/MM HH:mm", Locale.FRENCH).withZone(MADAGASCAR);
  private static final DateTimeFormatter HOUR =
      DateTimeFormatter.ofPattern("HH:mm").withZone(MADAGASCAR);

  /**
   * A conflict between two events, or within a single event that gathers several groups in a room
   * that is not shared (then first and second are the same event).
   */
  public record Conflict(TimetableIssueCode code, EventSnapshot first, EventSnapshot second) {
    public boolean involves(Predicate<EventSnapshot> predicate) {
      return predicate.test(first) || predicate.test(second);
    }

    /** Identity of the conflict, to tell the conflicts a change creates from the existing ones. */
    public String key() {
      var ids = Stream.of(first.eventId(), second.eventId()).sorted().toList();
      return code + ":" + ids.get(0) + ":" + ids.get(1);
    }
  }

  public List<Conflict> detect(Collection<EventSnapshot> events) {
    var sorted = events.stream().sorted(comparing(EventSnapshot::beginDatetime)).toList();
    var conflicts = new ArrayList<Conflict>();
    for (int i = 0; i < sorted.size(); i++) {
      var first = sorted.get(i);
      if (first.groups().size() > 1 && !first.isInSharedRoom()) {
        conflicts.add(new Conflict(ROOM_OVERLAP, first, first));
      }
      for (int j = i + 1;
          j < sorted.size() && sorted.get(j).beginDatetime().isBefore(first.endDatetime());
          j++) {
        var second = sorted.get(j);
        if (!first.overlaps(second)) {
          continue;
        }
        if (first.groupIds().stream().anyMatch(second.groupIds()::contains)) {
          conflicts.add(new Conflict(GROUP_OVERLAP, first, second));
        } else if (first.room() == second.room() && !first.isInSharedRoom()) {
          conflicts.add(new Conflict(ROOM_OVERLAP, first, second));
        }
      }
    }
    return conflicts;
  }

  /**
   * @param blocking whether an event of the conflict makes it an error rather than a warning
   */
  public static TimetableIssue toIssue(Conflict conflict, Predicate<EventSnapshot> blocking) {
    var first = conflict.first();
    var second = conflict.second();
    String message;
    if (first == second) {
      message =
          "%s réunit plusieurs groupes (%s) dans la salle %s, qui n'accueille qu'un groupe à la fois."
              .formatted(describe(first), first.groupRefs(), first.room());
    } else if (conflict.code() == GROUP_OVERLAP) {
      message =
          "Le groupe %s a deux créneaux qui se chevauchent : %s et %s."
              .formatted(sharedGroups(first, second), describe(first), describe(second));
    } else {
      message =
          "La salle %s est occupée deux fois en même temps : %s et %s."
              .formatted(first.room(), describe(first), describe(second));
    }
    var eventIds =
        Stream.of(first.eventId(), second.eventId())
            .filter(TimetableConflicts::isRealEventId)
            .distinct()
            .toList();
    return new TimetableIssue(
        conflict.involves(blocking) ? ERROR : WARNING, conflict.code(), null, message, eventIds);
  }

  /** Events that do not exist yet carry a provisional id. */
  public static String provisionalId(int index) {
    return "new-" + index;
  }

  private static boolean isRealEventId(String eventId) {
    return eventId != null && !eventId.startsWith("new-");
  }

  private static String sharedGroups(EventSnapshot first, EventSnapshot second) {
    return String.join(
        ", ",
        first.groups().stream()
            .filter(group -> second.groupIds().contains(group.id()))
            .map(EventSnapshot.SnapshotGroup::ref)
            .toList());
  }

  public static String describe(EventSnapshot event) {
    var label = event.title() == null ? String.valueOf(event.type()) : event.title();
    return "« %s » (%s–%s, %s)"
        .formatted(
            label,
            DAY.format(event.beginDatetime()),
            HOUR.format(event.endDatetime()),
            event.groups().isEmpty() ? "sans groupe" : event.groupRefs());
  }
}

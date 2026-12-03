package school.hei.haapi.service.timetable;

import static java.util.Comparator.naturalOrder;
import static java.util.stream.Collectors.toSet;
import static school.hei.haapi.endpoint.rest.model.TimetableChangeOperation.CREATE;
import static school.hei.haapi.endpoint.rest.model.TimetableChangeOperation.UPDATE;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.GROUP_OVERLAP;
import static school.hei.haapi.endpoint.rest.model.TimetableVersionStatus.PUBLISHED;
import static school.hei.haapi.endpoint.rest.model.TimetableVersionType.CORRECTION;
import static school.hei.haapi.endpoint.rest.model.TimetableVersionType.MANUAL;
import static school.hei.haapi.service.timetable.TimetableConflicts.MADAGASCAR;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;
import school.hei.haapi.model.User;
import school.hei.haapi.model.exception.BadRequestException;
import school.hei.haapi.model.timetable.EventSnapshot;
import school.hei.haapi.model.timetable.PlannedChange;
import school.hei.haapi.model.timetable.TimetableVersion;
import school.hei.haapi.repository.EventRepository;

/**
 * Edits of events made outside an import: they must not create an overlap, and those that touch the
 * timetable become a version of its history. Called inside the transaction of the edit, which holds
 * the timetable lock.
 */
@Service
@AllArgsConstructor
public class TimetableManualChangeService {
  private final EventRepository eventRepository;
  private final TimetableConflicts conflicts;
  private final TimetableVersionService versionService;

  /**
   * Refuses an edit that creates an overlap. The overlaps that already existed do not prevent an
   * unrelated edit, such as fixing a title.
   *
   * @param edited the events as they will be saved; a new event has a provisional id
   */
  public void checkNoNewOverlap(Collection<EventSnapshot> edited) {
    if (edited.isEmpty()) {
      return;
    }
    Instant from = edited.stream().map(EventSnapshot::beginDatetime).min(naturalOrder()).get();
    Instant to = edited.stream().map(EventSnapshot::endDatetime).max(naturalOrder()).get();
    var calendar = new LinkedHashMap<String, EventSnapshot>();
    eventRepository
        .findAllOverlapping(from, to)
        .forEach(event -> calendar.put(event.getId(), EventSnapshot.of(event)));
    var existingConflicts =
        conflicts.detect(calendar.values()).stream()
            .map(TimetableConflicts.Conflict::key)
            .collect(toSet());

    edited.forEach(event -> calendar.put(event.eventId(), event));
    var editedIds = edited.stream().map(EventSnapshot::eventId).collect(toSet());
    conflicts.detect(calendar.values()).stream()
        .filter(conflict -> conflict.involves(event -> editedIds.contains(event.eventId())))
        .filter(conflict -> !existingConflicts.contains(conflict.key()))
        .findFirst()
        .ifPresent(
            conflict -> {
              throw new BadRequestException(describeInEnglish(conflict));
            });
  }

  /** Records the edits that touch a published period as a MANUAL or CORRECTION version. */
  public void recordInHistory(List<PlannedChange> changes, User author, Instant now) {
    var publishedImports = versionService.getPublishedImports();
    var timetableChanges =
        changes.stream()
            .filter(
                change ->
                    Stream.of(change.before(), change.after())
                        .filter(Objects::nonNull)
                        .anyMatch(state -> isInTimetable(state, publishedImports)))
            .toList();
    if (timetableChanges.isEmpty()) {
      return;
    }
    boolean correctsThePast =
        timetableChanges.stream()
            .flatMap(change -> Stream.of(change.before(), change.after()))
            .filter(Objects::nonNull)
            .anyMatch(state -> state.isStartedAt(now));
    var version =
        TimetableVersion.builder()
            .type(correctsThePast ? CORRECTION : MANUAL)
            .status(PUBLISHED)
            .author(author)
            .build();
    versionService.publish(version, timetableChanges, List.of(), now);
  }

  private static boolean isInTimetable(EventSnapshot state, List<TimetableVersion> imports) {
    if (state.groups().isEmpty()) {
      return false;
    }
    var day = state.beginDatetime().atZone(MADAGASCAR).toLocalDate();
    return imports.stream()
        .anyMatch(
            version ->
                !day.isBefore(version.getPeriodStart()) && !day.isAfter(version.getPeriodEnd()));
  }

  private static String describeInEnglish(TimetableConflicts.Conflict conflict) {
    var first = conflict.first();
    var second = conflict.second();
    if (first == second) {
      return "Event %s gathers several groups (%s) in room %s, which hosts one group at a time"
          .formatted(label(first), first.groupRefs(), first.room());
    }
    var reason =
        conflict.code() == GROUP_OVERLAP
            ? "they share a group"
            : "they are in room " + first.room();
    return "Events %s and %s overlap: %s".formatted(label(first), label(second), reason);
  }

  private static String label(EventSnapshot event) {
    return "'%s' (%s)".formatted(event.title(), event.beginDatetime());
  }

  /** The changes an edit makes, from the events before and after it. */
  public static List<PlannedChange> changesBetween(
      List<EventSnapshot> before, List<EventSnapshot> after) {
    var beforeById = new LinkedHashMap<String, EventSnapshot>();
    before.forEach(state -> beforeById.put(state.eventId(), state));
    var changes = new ArrayList<PlannedChange>();
    for (EventSnapshot state : after) {
      var previous = beforeById.get(state.eventId());
      if (previous == null) {
        changes.add(PlannedChange.of(CREATE, state.eventId(), null, state));
      } else if (!previous.hasSameContentAs(state)) {
        changes.add(PlannedChange.of(UPDATE, state.eventId(), previous, state));
      }
    }
    return changes;
  }
}

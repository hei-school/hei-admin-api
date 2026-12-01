package school.hei.haapi.service.timetable;

import static java.util.Comparator.naturalOrder;
import static java.util.stream.Collectors.toMap;
import static school.hei.haapi.endpoint.rest.model.TimetableChangeOperation.CREATE;
import static school.hei.haapi.endpoint.rest.model.TimetableChangeOperation.DELETE;
import static school.hei.haapi.endpoint.rest.model.TimetableChangeOperation.RESURRECT;
import static school.hei.haapi.endpoint.rest.model.TimetableChangeOperation.UPDATE;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.EMPTIED_DAY;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.PAST_SLOT_NOT_IN_CALENDAR;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.PROMOTION_WITHOUT_SLOT;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.STARTED_EVENT_KEPT;
import static school.hei.haapi.endpoint.rest.model.TimetableSkipReason.STARTED;
import static school.hei.haapi.endpoint.rest.model.TimetableSkipReason.STARTED_BEFORE_PUBLICATION;
import static school.hei.haapi.endpoint.rest.model.TimetableSkipReason.TARGET_IN_PAST;
import static school.hei.haapi.service.timetable.TimetableConflicts.MADAGASCAR;
import static school.hei.haapi.service.timetable.TimetableConflicts.describe;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Component;
import school.hei.haapi.model.Event;
import school.hei.haapi.model.timetable.EventSnapshot;
import school.hei.haapi.model.timetable.PlannedChange;
import school.hei.haapi.model.timetable.TimetableIssue;
import school.hei.haapi.model.timetable.TimetableVersionChange;
import school.hei.haapi.repository.EventRepository;
import school.hei.haapi.repository.timetable.TimetableVersionChangeRepository;
import school.hei.haapi.service.timetable.TimetableDiff.SlotKey;

/** Computes what a publication or a rollback would do at a given time, without writing. */
@Component
@AllArgsConstructor
public class TimetablePlanner {
  private static final DateTimeFormatter DAY =
      DateTimeFormatter.ofPattern("EEEE dd/MM/yyyy", Locale.FRENCH);

  private final EventRepository eventRepository;
  private final TimetableVersionChangeRepository changeRepository;
  private final TimetableDiff diff;
  private final TimetableConflicts conflicts;

  /**
   * @param now the time the started events are judged by
   * @param previewedAt the time of the preview: a line already started then, and absent from the
   *     calendar, is an error; a line started since only is skipped
   */
  public TimetablePlan planImport(
      List<EventSnapshot> slots,
      ImportScope scope,
      LocalDate periodStart,
      LocalDate periodEnd,
      Instant now,
      Instant previewedAt) {
    Instant from = periodStart.atStartOfDay(MADAGASCAR).toInstant();
    Instant to = periodEnd.plusDays(1).atStartOfDay(MADAGASCAR).toInstant();
    var current =
        eventRepository
            .findAllByBeginDatetimeGreaterThanEqualAndBeginDatetimeLessThan(from, to)
            .stream()
            .map(EventSnapshot::of)
            .filter(event -> event.groupIds().stream().anyMatch(scope.groupIds()::contains))
            .toList();
    var existingKeys = new HashSet<SlotKey>();
    current.forEach(
        event ->
            event
                .groups()
                .forEach(
                    group -> existingKeys.add(new SlotKey(group.id(), event.beginDatetime()))));

    var result = diff.diff(slots, current, scope.groupIds());
    var issues = new ArrayList<TimetableIssue>();
    var changes =
        result.changes().stream()
            .map(change -> filterImportChange(change, existingKeys, now, previewedAt, issues))
            .toList();

    var finalState = applyOn(snapshotsById(eventRepository.findAllOverlapping(from, to)), changes);
    var fileEventIds = new HashSet<>(result.matchedEventIds());
    finalState.keySet().stream()
        .filter(eventId -> eventId.startsWith("new-"))
        .forEach(fileEventIds::add);
    conflicts.detect(finalState.values()).stream()
        .map(
            conflict ->
                TimetableConflicts.toIssue(
                    conflict,
                    event -> fileEventIds.contains(event.eventId()) && !event.isStartedAt(now)))
        .forEach(issues::add);
    issues.addAll(emptiedDays(slots, changes));
    issues.addAll(promotionsWithoutSlot(slots, changes, scope));
    return new TimetablePlan(
        changes, List.copyOf(issues), TimetableDiff.fingerprint(result.changes()));
  }

  private static PlannedChange filterImportChange(
      PlannedChange change,
      Set<SlotKey> existingKeys,
      Instant now,
      Instant previewedAt,
      List<TimetableIssue> issues) {
    if (change.operation() != CREATE) {
      if (!change.before().isStartedAt(now)) {
        return change;
      }
      issues.add(
          TimetableIssue.warning(
              STARTED_EVENT_KEPT,
              "%s a déjà commencé : il est conservé tel quel."
                  .formatted(describe(change.before()))));
      return change.skipped(STARTED);
    }
    var slot = change.after();
    if (!slot.isStartedAt(now)) {
      return change;
    }
    if (existingKeys.contains(SlotKey.of(slot))) {
      return change.skipped(STARTED);
    }
    if (slot.beginDatetime().isAfter(previewedAt)) {
      return change.skipped(STARTED_BEFORE_PUBLICATION);
    }
    issues.add(
        TimetableIssue.error(
            PAST_SLOT_NOT_IN_CALENDAR,
            null,
            ("%s est dans le passé et n'existe pas dans le calendrier : erreur de date ? Pour"
                    + " réimporter un semestre en cours, retirez les semaines passées du fichier.")
                .formatted(describe(slot))));
    return change.skipped(STARTED);
  }

  /**
   * Restores every event touched after a version as it was right after that version, except what
   * has started or would be restored in the past.
   */
  public TimetablePlan planRollback(int targetVersion, Instant now) {
    var targets = new LinkedHashMap<String, EventSnapshot>();
    changeRepository
        .findAllAppliedAfterVersion(targetVersion)
        .forEach(
            change -> {
              // Not putIfAbsent: a null target (the event did not exist yet) must be kept too.
              if (!targets.containsKey(change.getEventId())) {
                targets.put(change.getEventId(), firstStateOf(change));
              }
            });
    var currents =
        targets.isEmpty()
            ? Map.<String, Event>of()
            : eventRepository.findAllByIdIncludingDeleted(targets.keySet()).stream()
                .collect(toMap(Event::getId, Function.identity()));

    var rawChanges = new ArrayList<PlannedChange>();
    targets.forEach(
        (eventId, target) -> {
          var event = currents.get(eventId);
          var current = EventSnapshot.of(event);
          if (target == null) {
            if (!event.isDeleted()) {
              rawChanges.add(PlannedChange.of(DELETE, eventId, current, null));
            }
          } else if (event.isDeleted()) {
            rawChanges.add(PlannedChange.of(RESURRECT, eventId, current, target));
          } else if (!current.hasSameContentAs(target)) {
            rawChanges.add(PlannedChange.of(UPDATE, eventId, current, target));
          }
        });

    var issues = new ArrayList<TimetableIssue>();
    var changes =
        rawChanges.stream().map(change -> filterRollbackChange(change, now, issues)).toList();
    var touched =
        rawChanges.stream()
            .flatMap(change -> Stream.of(change.before(), change.after()))
            .filter(Objects::nonNull)
            .toList();
    if (!touched.isEmpty()) {
      Instant from = touched.stream().map(EventSnapshot::beginDatetime).min(naturalOrder()).get();
      Instant to = touched.stream().map(EventSnapshot::endDatetime).max(naturalOrder()).get();
      var restoredIds = new HashSet<String>();
      changes.stream()
          .filter(change -> change.isApplied() && change.after() != null)
          .forEach(change -> restoredIds.add(change.eventId()));
      var finalState =
          applyOn(snapshotsById(eventRepository.findAllOverlapping(from, to)), changes);
      conflicts.detect(finalState.values()).stream()
          .map(
              conflict ->
                  TimetableConflicts.toIssue(
                      conflict, event -> restoredIds.contains(event.eventId())))
          .forEach(issues::add);
    }
    return new TimetablePlan(changes, List.copyOf(issues), TimetableDiff.fingerprint(rawChanges));
  }

  /** The state of the event right after the target version: before its first later change. */
  private static EventSnapshot firstStateOf(TimetableVersionChange change) {
    return change.getOperation() == CREATE ? null : change.getBefore();
  }

  private static PlannedChange filterRollbackChange(
      PlannedChange change, Instant now, List<TimetableIssue> issues) {
    var current = change.before();
    if (change.operation() != RESURRECT && current.isStartedAt(now)) {
      issues.add(
          TimetableIssue.warning(
              STARTED_EVENT_KEPT,
              "%s a déjà commencé : il est conservé tel quel.".formatted(describe(current))));
      return change.skipped(STARTED);
    }
    if (change.after() != null && change.after().isStartedAt(now)) {
      issues.add(
          TimetableIssue.warning(
              STARTED_EVENT_KEPT,
              "%s ne peut pas être restauré dans le passé.".formatted(describe(change.after()))));
      return change.skipped(TARGET_IN_PAST);
    }
    return change;
  }

  private static Map<String, EventSnapshot> snapshotsById(List<Event> events) {
    var byId = new LinkedHashMap<String, EventSnapshot>();
    events.forEach(event -> byId.put(event.getId(), EventSnapshot.of(event)));
    return byId;
  }

  /** The calendar once the applied changes are written; created events get a provisional id. */
  static Map<String, EventSnapshot> applyOn(
      Map<String, EventSnapshot> calendar, Collection<PlannedChange> changes) {
    var result = new LinkedHashMap<>(calendar);
    int created = 0;
    for (PlannedChange change : changes) {
      if (!change.isApplied()) {
        continue;
      }
      switch (change.operation()) {
        case CREATE -> {
          var provisionalId = TimetableConflicts.provisionalId(created++);
          result.put(provisionalId, change.after().withEventId(provisionalId));
        }
        case DELETE -> result.remove(change.eventId());
        case UPDATE, RESURRECT -> result.put(change.eventId(), change.after());
      }
    }
    return result;
  }

  private static List<TimetableIssue> emptiedDays(
      List<EventSnapshot> slots, List<PlannedChange> changes) {
    var daysWithSlots = new HashSet<LocalDate>();
    slots.forEach(slot -> daysWithSlots.add(dayOf(slot.beginDatetime())));
    var emptiedDays = new TreeSet<LocalDate>();
    changes.stream()
        .filter(change -> change.isApplied() && change.operation() == DELETE)
        .map(change -> dayOf(change.before().beginDatetime()))
        .filter(day -> !daysWithSlots.contains(day))
        .forEach(emptiedDays::add);
    return emptiedDays.stream()
        .map(
            day ->
                TimetableIssue.warning(
                    EMPTIED_DAY,
                    "Aucune ligne le %s : tous les événements à venir de ce jour seront supprimés."
                        .formatted(DAY.format(day))))
        .toList();
  }

  private static List<TimetableIssue> promotionsWithoutSlot(
      List<EventSnapshot> slots, List<PlannedChange> changes, ImportScope scope) {
    var promotionsWithSlots = new HashSet<String>();
    slots.forEach(
        slot ->
            slot.groups()
                .forEach(
                    group ->
                        promotionsWithSlots.add(scope.promotionRefByGroupId().get(group.id()))));
    var emptied = new TreeSet<String>();
    changes.stream()
        .filter(change -> change.isApplied() && change.operation() == DELETE)
        .flatMap(change -> change.before().groups().stream())
        .map(group -> scope.promotionRefByGroupId().get(group.id()))
        .filter(ref -> ref != null && !promotionsWithSlots.contains(ref))
        .forEach(emptied::add);
    return emptied.stream()
        .map(
            ref ->
                TimetableIssue.warning(
                    PROMOTION_WITHOUT_SLOT,
                    ("La promotion %s n'a aucune ligne dans le fichier : tous ses événements à"
                            + " venir de la période seront supprimés.")
                        .formatted(ref)))
        .toList();
  }

  private static LocalDate dayOf(Instant instant) {
    return instant.atZone(MADAGASCAR).toLocalDate();
  }
}

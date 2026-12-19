package school.hei.haapi.service.timetable;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Comparator.comparing;
import static school.hei.haapi.endpoint.rest.model.TimetableChangeOperation.CREATE;
import static school.hei.haapi.endpoint.rest.model.TimetableChangeOperation.DELETE;
import static school.hei.haapi.endpoint.rest.model.TimetableChangeOperation.UPDATE;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import school.hei.haapi.model.timetable.EventSnapshot;
import school.hei.haapi.model.timetable.EventSnapshot.SnapshotGroup;
import school.hei.haapi.model.timetable.PlannedChange;

/**
 * Compares the target state described by a file with the events of its scope, like a virtual DOM
 * diff keyed by (group, begin). The result does not depend on the current time: the changes on
 * started events are filtered afterwards, so that the fingerprint stays stable between the preview
 * and the publication.
 */
@Component
public class TimetableDiff {
  private static final Comparator<PlannedChange> CHANGE_ORDER =
      comparing((PlannedChange change) -> change.reference().beginDatetime())
          .thenComparing(change -> change.reference().groupRefs())
          .thenComparing(PlannedChange::operation);

  public record SlotKey(String groupId, Instant begin) {
    static SlotKey of(EventSnapshot slot) {
      return new SlotKey(slot.groups().getFirst().id(), slot.beginDatetime());
    }
  }

  /**
   * @param changes every change needed to turn the current events into the target, sorted
   * @param matchedEventIds existing events that a line of the file describes
   */
  public record Result(List<PlannedChange> changes, Set<String> matchedEventIds) {}

  /**
   * @param target one snapshot per line of the file, each with a single group and no event id
   * @param current the events that begin in the period and have a group of the scope
   */
  public Result diff(
      List<EventSnapshot> target, List<EventSnapshot> current, Set<String> scopeGroupIds) {
    var original = new HashMap<String, EventSnapshot>();
    var desired = new LinkedHashMap<String, EventSnapshot>();
    var eventIdsByKey = new HashMap<SlotKey, List<String>>();

    current.stream()
        .sorted(comparing(EventSnapshot::eventId))
        .forEach(
            event -> {
              original.put(event.eventId(), event);
              var inScope =
                  event.groups().stream()
                      .filter(group -> scopeGroupIds.contains(group.id()))
                      .toList();
              var outOfScope =
                  event.groups().stream()
                      .filter(group -> !scopeGroupIds.contains(group.id()))
                      .toList();
              if (!outOfScope.isEmpty()) {
                // The other promotions keep the event, the groups of the scope leave it.
                desired.put(event.eventId(), event.withGroups(outOfScope));
                return;
              }
              // One group per event: the event stays with its first group only.
              SnapshotGroup keeper = inScope.getFirst();
              desired.put(event.eventId(), event.withGroups(List.of(keeper)));
              eventIdsByKey
                  .computeIfAbsent(
                      new SlotKey(keeper.id(), event.beginDatetime()), key -> new ArrayList<>())
                  .add(event.eventId());
            });

    var matchedKeys = new HashSet<SlotKey>();
    var matchedEventIds = new HashSet<String>();
    var creations = new ArrayList<PlannedChange>();
    for (EventSnapshot slot : target) {
      var key = SlotKey.of(slot);
      matchedKeys.add(key);
      var eventIds = eventIdsByKey.get(key);
      if (eventIds == null) {
        creations.add(PlannedChange.of(CREATE, null, null, slot));
        continue;
      }
      var keeperId = eventIds.getFirst();
      matchedEventIds.add(keeperId);
      desired.put(keeperId, slot.withEventId(keeperId));
      eventIds.stream().skip(1).forEach(duplicateId -> desired.put(duplicateId, null));
    }
    eventIdsByKey.forEach(
        (key, eventIds) -> {
          if (!matchedKeys.contains(key)) {
            eventIds.forEach(eventId -> desired.put(eventId, null));
          }
        });

    var changes = new ArrayList<>(creations);
    desired.forEach(
        (eventId, wanted) -> {
          var before = original.get(eventId);
          if (wanted == null) {
            changes.add(PlannedChange.of(DELETE, eventId, before, null));
          } else if (!before.hasSameContentAs(wanted)) {
            changes.add(PlannedChange.of(UPDATE, eventId, before, wanted));
          }
        });
    changes.sort(CHANGE_ORDER);
    return new Result(List.copyOf(changes), Set.copyOf(matchedEventIds));
  }

  /** Fingerprint of a set of changes, whatever their order and their skip reasons. */
  public static String fingerprint(List<PlannedChange> changes) {
    try {
      var digest = MessageDigest.getInstance("SHA-256");
      changes.stream()
          .map(PlannedChange::canonicalContent)
          .sorted()
          .forEach(line -> digest.update((line + "\n").getBytes(UTF_8)));
      return HexFormat.of().formatHex(digest.digest());
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is always available", e);
    }
  }
}

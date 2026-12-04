package school.hei.haapi.model.timetable;

import static school.hei.haapi.endpoint.rest.model.TimetableChangeOperation.CREATE;

import com.fasterxml.jackson.annotation.JsonIgnore;
import school.hei.haapi.endpoint.rest.model.TimetableChangeOperation;
import school.hei.haapi.endpoint.rest.model.TimetableSkipReason;

/**
 * A change computed by a diff, before it is written. It is applied only when it has no skip reason.
 */
public record PlannedChange(
    TimetableChangeOperation operation,
    String eventId,
    EventSnapshot before,
    EventSnapshot after,
    TimetableSkipReason skipReason) {

  public static PlannedChange of(
      TimetableChangeOperation operation,
      String eventId,
      EventSnapshot before,
      EventSnapshot after) {
    return new PlannedChange(operation, eventId, before, after, null);
  }

  @JsonIgnore
  public boolean isApplied() {
    return skipReason == null;
  }

  public PlannedChange skipped(TimetableSkipReason reason) {
    return new PlannedChange(operation, eventId, before, after, reason);
  }

  public PlannedChange withEventId(String newEventId) {
    return new PlannedChange(
        operation,
        newEventId,
        before,
        after == null ? null : after.withEventId(newEventId),
        skipReason);
  }

  /** The state the change starts from: before, or after for a creation. */
  public EventSnapshot reference() {
    return operation == CREATE ? after : before;
  }

  public String canonicalContent() {
    return String.join(
        "#",
        operation.name(),
        String.valueOf(eventId),
        before == null ? "-" : before.canonicalContent(),
        after == null ? "-" : after.canonicalContent());
  }
}

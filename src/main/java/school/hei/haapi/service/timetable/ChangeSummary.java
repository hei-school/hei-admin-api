package school.hei.haapi.service.timetable;

import java.util.Collection;
import school.hei.haapi.endpoint.rest.model.TimetableChangeOperation;
import school.hei.haapi.model.timetable.PlannedChange;

/** Counts of written changes per operation, and of skipped ones. */
public record ChangeSummary(int created, int updated, int deleted, int resurrected, int skipped) {

  public static ChangeSummary of(Collection<PlannedChange> changes) {
    return new ChangeSummary(
        countApplied(changes, TimetableChangeOperation.CREATE),
        countApplied(changes, TimetableChangeOperation.UPDATE),
        countApplied(changes, TimetableChangeOperation.DELETE),
        countApplied(changes, TimetableChangeOperation.RESURRECT),
        (int) changes.stream().filter(change -> !change.isApplied()).count());
  }

  private static int countApplied(
      Collection<PlannedChange> changes, TimetableChangeOperation operation) {
    return (int)
        changes.stream()
            .filter(change -> change.isApplied() && change.operation() == operation)
            .count();
  }
}

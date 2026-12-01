package school.hei.haapi.service.timetable;

import java.util.Collection;
import school.hei.haapi.endpoint.rest.model.TimetableChangeOperation;
import school.hei.haapi.model.timetable.PlannedChange;
import school.hei.haapi.repository.timetable.TimetableVersionChangeRepository.ChangeCount;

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

  public static ChangeSummary ofCounts(Collection<ChangeCount> counts) {
    return new ChangeSummary(
        sumApplied(counts, TimetableChangeOperation.CREATE),
        sumApplied(counts, TimetableChangeOperation.UPDATE),
        sumApplied(counts, TimetableChangeOperation.DELETE),
        sumApplied(counts, TimetableChangeOperation.RESURRECT),
        (int)
            counts.stream()
                .filter(count -> !count.getApplied())
                .mapToLong(ChangeCount::getTotal)
                .sum());
  }

  private static int countApplied(
      Collection<PlannedChange> changes, TimetableChangeOperation operation) {
    return (int)
        changes.stream()
            .filter(change -> change.isApplied() && change.operation() == operation)
            .count();
  }

  private static int sumApplied(
      Collection<ChangeCount> counts, TimetableChangeOperation operation) {
    return (int)
        counts.stream()
            .filter(count -> count.getApplied() && count.getOperation() == operation)
            .mapToLong(ChangeCount::getTotal)
            .sum();
  }
}

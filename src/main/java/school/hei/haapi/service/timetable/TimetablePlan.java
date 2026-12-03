package school.hei.haapi.service.timetable;

import static school.hei.haapi.endpoint.rest.model.TimetablePreviewStatus.BLOCKED;
import static school.hei.haapi.endpoint.rest.model.TimetablePreviewStatus.EMPTY;
import static school.hei.haapi.endpoint.rest.model.TimetablePreviewStatus.READY;

import java.util.List;
import school.hei.haapi.endpoint.rest.model.TimetablePreviewStatus;
import school.hei.haapi.model.timetable.PlannedChange;
import school.hei.haapi.model.timetable.TimetableIssue;

/**
 * What a publication or a rollback would do now.
 *
 * @param fingerprint of the changes before the filter of started events
 */
public record TimetablePlan(
    List<PlannedChange> changes, List<TimetableIssue> issues, String fingerprint) {

  public boolean hasErrors() {
    return issues.stream().anyMatch(TimetableIssue::isError);
  }

  public boolean hasAppliedChanges() {
    return changes.stream().anyMatch(PlannedChange::isApplied);
  }

  public TimetablePreviewStatus status() {
    if (hasErrors()) {
      return BLOCKED;
    }
    return hasAppliedChanges() ? READY : EMPTY;
  }
}

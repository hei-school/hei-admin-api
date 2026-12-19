package school.hei.haapi.model.timetable;

import static school.hei.haapi.endpoint.rest.model.TimetableIssueSeverity.ERROR;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueSeverity.WARNING;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;
import school.hei.haapi.endpoint.rest.model.TimetableIssueCode;
import school.hei.haapi.endpoint.rest.model.TimetableIssueSeverity;

/** An error (blocks the publication) or a warning, with a message in French for the user. */
public record TimetableIssue(
    TimetableIssueSeverity severity,
    TimetableIssueCode code,
    Integer line,
    String message,
    List<String> eventIds) {

  public static TimetableIssue error(TimetableIssueCode code, Integer line, String message) {
    return new TimetableIssue(ERROR, code, line, message, List.of());
  }

  public static TimetableIssue warning(TimetableIssueCode code, String message) {
    return new TimetableIssue(WARNING, code, null, message, List.of());
  }

  @JsonIgnore
  public boolean isError() {
    return severity == ERROR;
  }
}

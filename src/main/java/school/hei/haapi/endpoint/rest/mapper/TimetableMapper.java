package school.hei.haapi.endpoint.rest.mapper;

import java.util.List;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Component;
import school.hei.haapi.endpoint.rest.model.GroupIdentifier;
import school.hei.haapi.endpoint.rest.model.TimetableChange;
import school.hei.haapi.endpoint.rest.model.TimetableChangeSummary;
import school.hei.haapi.endpoint.rest.model.TimetableImport;
import school.hei.haapi.endpoint.rest.model.TimetableImportFile;
import school.hei.haapi.endpoint.rest.model.TimetableIssue;
import school.hei.haapi.endpoint.rest.model.TimetableRollbackPreview;
import school.hei.haapi.endpoint.rest.model.TimetableScope;
import school.hei.haapi.endpoint.rest.model.TimetableSlot;
import school.hei.haapi.endpoint.rest.model.TimetableVersion;
import school.hei.haapi.model.timetable.EventSnapshot;
import school.hei.haapi.model.timetable.PlannedChange;
import school.hei.haapi.service.timetable.ChangeSummary;
import school.hei.haapi.service.timetable.TimetablePlan;

@Component
@AllArgsConstructor
public class TimetableMapper {
  private final UserMapper userMapper;
  private final PlaceMapper placeMapper;
  private final RoomMapper roomMapper;

  public TimetableImport toRest(school.hei.haapi.model.timetable.TimetableImport domain) {
    return new TimetableImport()
        .id(domain.getId())
        .status(domain.getStatus())
        .fileName(domain.getFileName())
        .scope(
            new TimetableScope()
                .allPromotions(domain.isAllPromotions())
                .promotionIds(domain.getPromotionIds()))
        .periodStart(domain.getPeriodStart())
        .periodEnd(domain.getPeriodEnd())
        .createdAt(domain.getCreatedAt())
        .createdBy(userMapper.toIdentifier(domain.getCreatedBy()))
        .summary(toRest(ChangeSummary.of(domain.getChanges())))
        .issues(toRestIssues(domain.getIssues()))
        .changes(toRestChanges(domain.getChanges()));
  }

  public TimetableImportFile toRestFile(
      school.hei.haapi.model.timetable.TimetableImport domain, String url) {
    return new TimetableImportFile().fileName(domain.getFileName()).url(url);
  }

  public TimetableVersion toRest(
      school.hei.haapi.model.timetable.TimetableVersion domain, ChangeSummary summary) {
    var timetableImport = domain.getTimetableImport();
    return new TimetableVersion()
        .id(domain.getId())
        .number(domain.getNumber())
        .type(domain.getType())
        .status(domain.getStatus())
        .importId(timetableImport == null ? null : timetableImport.getId())
        .rollbackTarget(domain.getRollbackTarget())
        .periodStart(domain.getPeriodStart())
        .periodEnd(domain.getPeriodEnd())
        .createdAt(domain.getCreatedAt())
        .publishedAt(domain.getPublishedAt())
        .author(userMapper.toIdentifier(domain.getAuthor()))
        .summary(toRest(summary))
        .issues(toRestIssues(domain.getIssues()));
  }

  public TimetableRollbackPreview toRest(int targetVersion, TimetablePlan plan) {
    return new TimetableRollbackPreview()
        .targetVersion(targetVersion)
        .status(plan.status())
        .previewHash(plan.fingerprint())
        .summary(toRest(ChangeSummary.of(plan.changes())))
        .issues(toRestIssues(plan.issues()))
        .changes(toRestChanges(plan.changes()));
  }

  public List<TimetableChange> toRestChanges(List<PlannedChange> changes) {
    return changes.stream().map(this::toRest).toList();
  }

  private TimetableChange toRest(PlannedChange change) {
    return new TimetableChange()
        .operation(change.operation())
        .eventId(change.eventId())
        .before(toRest(change.before()))
        .after(toRest(change.after()))
        .applied(change.isApplied())
        .skipReason(change.skipReason());
  }

  private TimetableSlot toRest(EventSnapshot snapshot) {
    if (snapshot == null) {
      return null;
    }
    return new TimetableSlot()
        .eventId(snapshot.eventId())
        .groups(
            snapshot.groups().stream()
                .map(group -> new GroupIdentifier().id(group.id()).ref(group.ref()))
                .toList())
        .beginDatetime(snapshot.beginDatetime())
        .endDatetime(snapshot.endDatetime())
        .eventType(snapshot.type())
        .room(snapshot.room() == null ? null : roomMapper.toRest(snapshot.room()))
        .place(snapshot.place() == null ? null : placeMapper.toRest(snapshot.place()))
        .courseId(snapshot.courseId())
        .courseCode(snapshot.courseCode())
        .plannerId(snapshot.plannerId())
        .plannerRef(snapshot.plannerRef())
        .isOnline(snapshot.online())
        .title(snapshot.title());
  }

  private static List<TimetableIssue> toRestIssues(
      List<school.hei.haapi.model.timetable.TimetableIssue> issues) {
    return issues.stream()
        .map(
            issue ->
                new TimetableIssue()
                    .severity(issue.severity())
                    .code(issue.code())
                    .line(issue.line())
                    .message(issue.message())
                    .eventIds(issue.eventIds()))
        .toList();
  }

  private static TimetableChangeSummary toRest(ChangeSummary summary) {
    return new TimetableChangeSummary()
        .created(summary.created())
        .updated(summary.updated())
        .deleted(summary.deleted())
        .resurrected(summary.resurrected())
        .skipped(summary.skipped());
  }
}

package school.hei.haapi.service.timetable;

import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.PUBLICATION_ABANDONED;
import static school.hei.haapi.endpoint.rest.model.TimetableVersionStatus.FAILED;
import static school.hei.haapi.endpoint.rest.model.TimetableVersionStatus.PENDING;
import static school.hei.haapi.endpoint.rest.model.TimetableVersionStatus.PUBLISHED;
import static school.hei.haapi.endpoint.rest.model.TimetableVersionType.IMPORT;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import school.hei.haapi.model.exception.BadRequestException;
import school.hei.haapi.model.exception.NotFoundException;
import school.hei.haapi.model.timetable.PlannedChange;
import school.hei.haapi.model.timetable.TimetableIssue;
import school.hei.haapi.model.timetable.TimetableVersion;
import school.hei.haapi.model.timetable.TimetableVersionChange;
import school.hei.haapi.repository.timetable.TimetableVersionChangeRepository;
import school.hei.haapi.repository.timetable.TimetableVersionRepository;

@Slf4j
@Service
@AllArgsConstructor
public class TimetableVersionService {
  /** Longer than every retry of the publication consumer: a version still pending is lost. */
  static final Duration ABANDONED_AFTER = Duration.ofHours(1);

  private final TimetableVersionRepository versionRepository;
  private final TimetableVersionChangeRepository changeRepository;

  public TimetableVersion getById(String versionId) {
    return versionRepository
        .findById(versionId)
        .orElseThrow(
            () ->
                new NotFoundException(
                    "Timetable version with id #%s not found".formatted(versionId)));
  }

  public List<TimetableVersion> getVersions(Pageable pageable) {
    return versionRepository.findAllByOrderByCreatedAtDesc(pageable);
  }

  public List<TimetableVersionChange> getChanges(String versionId, Pageable pageable) {
    getById(versionId);
    return changeRepository.findAllByVersionIdOrderByPosition(versionId, pageable);
  }

  public ChangeSummary getSummary(String versionId) {
    return ChangeSummary.ofCounts(changeRepository.countByVersionId(versionId));
  }

  public int getLastNumber() {
    return versionRepository.findLastNumber();
  }

  public boolean exists(int versionNumber) {
    return versionRepository.existsByNumber(versionNumber);
  }

  /** The published import versions, whose periods make the events part of the timetable. */
  public List<TimetableVersion> getPublishedImports() {
    return versionRepository.findAllByTypeAndStatus(IMPORT, PUBLISHED);
  }

  /** Only one publication or rollback at a time; one pending for too long is abandoned. */
  public void ensureNoPendingVersion(Instant now) {
    versionRepository
        .findByStatus(PENDING)
        .ifPresent(
            pending -> {
              if (pending.getCreatedAt().plus(ABANDONED_AFTER).isAfter(now)) {
                throw new BadRequestException(
                    "Timetable version #%s is still being published".formatted(pending.getId()));
              }
              log.warn("Timetable version #{} abandoned while pending", pending.getId());
              fail(
                  pending,
                  List.of(
                      TimetableIssue.error(
                          PUBLICATION_ABANDONED,
                          null,
                          "La publication n'a pas abouti à temps : elle a été abandonnée.")));
              versionRepository.flush();
            });
  }

  public TimetableVersion savePending(TimetableVersion version) {
    return versionRepository.save(version.toBuilder().status(PENDING).build());
  }

  public void fail(TimetableVersion version, List<TimetableIssue> issues) {
    versionRepository.save(version.toBuilder().status(FAILED).issues(issues).build());
  }

  /** Numbers the version, then stores its changes in order. */
  public TimetableVersion publish(
      TimetableVersion version,
      List<PlannedChange> changes,
      List<TimetableIssue> issues,
      Instant now) {
    var published =
        versionRepository.save(
            version.toBuilder()
                .number(versionRepository.findLastNumber() + 1)
                .status(PUBLISHED)
                .issues(issues)
                .publishedAt(now)
                .build());
    var rows = new ArrayList<TimetableVersionChange>();
    for (int position = 0; position < changes.size(); position++) {
      rows.add(TimetableVersionChange.of(published, position, changes.get(position)));
    }
    changeRepository.saveAll(rows);
    return published;
  }
}

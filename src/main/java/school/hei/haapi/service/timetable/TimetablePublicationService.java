package school.hei.haapi.service.timetable;

import static school.hei.haapi.endpoint.rest.model.TimetableImportStatus.PUBLISHED;
import static school.hei.haapi.endpoint.rest.model.TimetableImportStatus.READY;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.CALENDAR_CHANGED;
import static school.hei.haapi.endpoint.rest.model.TimetableVersionStatus.PENDING;
import static school.hei.haapi.endpoint.rest.model.TimetableVersionType.IMPORT;
import static school.hei.haapi.endpoint.rest.model.TimetableVersionType.ROLLBACK;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import school.hei.haapi.endpoint.event.EventProducer;
import school.hei.haapi.endpoint.event.model.TimetablePublicationRequested;
import school.hei.haapi.model.User;
import school.hei.haapi.model.exception.BadRequestException;
import school.hei.haapi.model.timetable.TimetableImport;
import school.hei.haapi.model.timetable.TimetableIssue;
import school.hei.haapi.model.timetable.TimetableVersion;
import school.hei.haapi.repository.timetable.TimetableImportRepository;

/**
 * Publications and rollbacks: both are requested synchronously, then written asynchronously by
 * {@link #publish(String)}, which recomputes the plan and gives up when the calendar changed since
 * the preview.
 */
@Slf4j
@Service
@AllArgsConstructor
public class TimetablePublicationService {
  private final TimetableImportService importService;
  private final TimetableImportRepository importRepository;
  private final TimetableVersionService versionService;
  private final TimetablePlanner planner;
  private final TimetableChangeApplier applier;
  private final TimetableLock lock;
  private final EventProducer<TimetablePublicationRequested> eventProducer;
  private final Clock clock;

  @Transactional
  public TimetableVersion requestPublication(String importId, User author) {
    lock.acquire();
    var timetableImport = importService.getById(importId);
    if (timetableImport.getStatus() != READY) {
      throw new BadRequestException(
          "Only a READY timetable import can be published, import #%s is %s"
              .formatted(importId, timetableImport.getStatus()));
    }
    versionService.ensureNoPendingVersion(clock.instant());
    return requestWriting(
        TimetableVersion.builder()
            .type(IMPORT)
            .timetableImport(timetableImport)
            .periodStart(timetableImport.getPeriodStart())
            .periodEnd(timetableImport.getPeriodEnd())
            .diffHash(timetableImport.getDiffHash())
            .previewedAt(timetableImport.getPreviewedAt())
            .author(author)
            .build());
  }

  @Transactional(readOnly = true)
  public TimetablePlan previewRollback(int targetVersion) {
    checkRollbackTarget(targetVersion);
    return planner.planRollback(targetVersion, clock.instant());
  }

  @Transactional
  public TimetableVersion requestRollback(int targetVersion, String previewHash, User author) {
    lock.acquire();
    var now = clock.instant();
    checkRollbackTarget(targetVersion);
    var plan = planner.planRollback(targetVersion, now);
    if (!plan.fingerprint().equals(previewHash)) {
      throw new BadRequestException(
          "The timetable changed since the rollback preview: preview it again");
    }
    switch (plan.status()) {
      case BLOCKED -> throw new BadRequestException("The rollback is blocked by overlaps");
      case EMPTY ->
          throw new BadRequestException(
              "Nothing to roll back to version %d".formatted(targetVersion));
      case READY -> versionService.ensureNoPendingVersion(now);
    }
    return requestWriting(
        TimetableVersion.builder()
            .type(ROLLBACK)
            .rollbackTarget(targetVersion)
            .diffHash(plan.fingerprint())
            .previewedAt(now)
            .author(author)
            .build());
  }

  private TimetableVersion requestWriting(TimetableVersion version) {
    var pending = versionService.savePending(version);
    eventProducer.accept(
        List.of(TimetablePublicationRequested.builder().versionId(pending.getId()).build()));
    return pending;
  }

  private void checkRollbackTarget(int targetVersion) {
    if (targetVersion < 0) {
      throw new BadRequestException("Target version must be positive or zero");
    }
    if (targetVersion >= versionService.getLastNumber()) {
      throw new BadRequestException(
          "Version %d is not an earlier published version".formatted(targetVersion));
    }
  }

  /** Writes a pending version into the calendar. Idempotent: SQS may deliver twice. */
  @Transactional
  public void publish(String versionId) {
    lock.acquire();
    var version = versionService.getById(versionId);
    if (version.getStatus() != PENDING) {
      log.info("Timetable version #{} is already {}", versionId, version.getStatus());
      return;
    }
    var now = clock.instant();
    var plan =
        switch (version.getType()) {
          case IMPORT -> planImport(version.getTimetableImport(), now);
          case ROLLBACK -> planner.planRollback(version.getRollbackTarget(), now);
          case MANUAL, CORRECTION ->
              throw new IllegalStateException(
                  "Manual timetable version #%s is never pending".formatted(versionId));
        };
    if (!plan.fingerprint().equals(version.getDiffHash())) {
      versionService.fail(
          version,
          List.of(
              TimetableIssue.error(
                  CALENDAR_CHANGED,
                  null,
                  "Le calendrier a changé depuis l'aperçu : relancez l'aperçu avant de publier.")));
      return;
    }
    if (plan.hasErrors()) {
      versionService.fail(version, plan.issues());
      return;
    }
    versionService.publish(version, applier.apply(plan.changes(), now), plan.issues(), now);
    if (version.getType() == IMPORT) {
      importRepository.save(version.getTimetableImport().toBuilder().status(PUBLISHED).build());
    }
  }

  private TimetablePlan planImport(TimetableImport timetableImport, Instant now) {
    return planner.planImport(
        timetableImport.getSlots(),
        importService.getScope(timetableImport),
        timetableImport.getPeriodStart(),
        timetableImport.getPeriodEnd(),
        now,
        timetableImport.getPreviewedAt());
  }
}

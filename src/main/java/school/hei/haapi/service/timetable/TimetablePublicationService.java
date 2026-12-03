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
 * Publications: requested synchronously, then written asynchronously by {@link #publish(String)},
 * which recomputes the plan and gives up when the calendar changed since the preview.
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

  private TimetableVersion requestWriting(TimetableVersion version) {
    var pending = versionService.savePending(version);
    eventProducer.accept(
        List.of(TimetablePublicationRequested.builder().versionId(pending.getId()).build()));
    return pending;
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
          case ROLLBACK, MANUAL, CORRECTION ->
              throw new IllegalStateException(
                  "Only an import version can be published, version #%s is %s"
                      .formatted(versionId, version.getType()));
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

package school.hei.haapi.service.timetable;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;
import static school.hei.haapi.endpoint.rest.model.EventType.COURSE;
import static school.hei.haapi.endpoint.rest.model.EventType.EXAM;
import static school.hei.haapi.endpoint.rest.model.EventType.INTEGRATION;
import static school.hei.haapi.endpoint.rest.model.EventType.SEMINAR;
import static school.hei.haapi.endpoint.rest.model.EventType.SUPPORT_SESSION;
import static school.hei.haapi.endpoint.rest.model.TimetableImportStatus.BLOCKED;
import static school.hei.haapi.endpoint.rest.model.TimetableImportStatus.EMPTY;
import static school.hei.haapi.endpoint.rest.model.TimetableImportStatus.INVALID;
import static school.hei.haapi.endpoint.rest.model.TimetableImportStatus.READY;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.DUPLICATE_SLOT;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.INVALID_ROW;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.NO_SLOT;
import static school.hei.haapi.model.Event.PlaceName.IVANDRY;
import static school.hei.haapi.service.timetable.TimetableConflicts.MADAGASCAR;

import java.io.File;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import lombok.AllArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import school.hei.haapi.endpoint.rest.model.EventType;
import school.hei.haapi.model.Course;
import school.hei.haapi.model.Group;
import school.hei.haapi.model.Promotion;
import school.hei.haapi.model.User;
import school.hei.haapi.model.exception.NotFoundException;
import school.hei.haapi.model.timetable.EventSnapshot;
import school.hei.haapi.model.timetable.EventSnapshot.SnapshotGroup;
import school.hei.haapi.model.timetable.TimetableImport;
import school.hei.haapi.model.timetable.TimetableIssue;
import school.hei.haapi.repository.CourseRepository;
import school.hei.haapi.repository.GroupRepository;
import school.hei.haapi.repository.PromotionRepository;
import school.hei.haapi.repository.UserRepository;
import school.hei.haapi.repository.timetable.TimetableImportRepository;
import school.hei.haapi.service.MultipartFileConverter;
import school.hei.haapi.service.aws.FileService;
import school.hei.haapi.service.timetable.TimetableDiff.SlotKey;

/** Reads an uploaded timetable and computes its preview. Writes nothing in the calendar. */
@Service
@AllArgsConstructor
public class TimetableImportService {
  private static final long FILE_URL_SECONDS = 3600L;
  private static final DateTimeFormatter SLOT_START =
      DateTimeFormatter.ofPattern("dd/MM/yyyy à HH:mm").withZone(MADAGASCAR);
  private static final Map<EventType, String> TYPE_LABELS =
      Map.of(
          COURSE,
          "Cours",
          EXAM,
          "Examen",
          SEMINAR,
          "Séminaire",
          INTEGRATION,
          "Intégration",
          SUPPORT_SESSION,
          "Séance de soutien",
          EventType.OTHER,
          "Autre");

  private final TimetableImportRepository importRepository;
  private final PromotionRepository promotionRepository;
  private final GroupRepository groupRepository;
  private final CourseRepository courseRepository;
  private final UserRepository userRepository;
  private final TimetableWorkbook workbook;
  private final TimetablePlanner planner;
  private final FileService fileService;
  private final MultipartFileConverter multipartFileConverter;
  private final Clock clock;

  public TimetableImport getById(String importId) {
    return importRepository
        .findById(importId)
        .orElseThrow(
            () ->
                new NotFoundException(
                    "Timetable import with id #%s not found".formatted(importId)));
  }

  public List<TimetableImport> getImports(Pageable pageable) {
    return importRepository.findAllByOrderByCreatedAtDesc(pageable);
  }

  public String getFileUrl(String importId) {
    return fileService.getPresignedUrl(getById(importId).getFileKey(), FILE_URL_SECONDS);
  }

  @Transactional
  public TimetableImport createImport(
      MultipartFile multipartFile, List<String> promotionIds, User author) {
    var now = clock.instant();
    var scope = getScope(promotionIds);
    File file = multipartFileConverter.apply(multipartFile);
    var fileName = Objects.requireNonNullElse(multipartFile.getOriginalFilename(), "edt.xlsx");
    var fileKey = "TIMETABLE/%s/%s".formatted(UUID.randomUUID(), fileName);
    fileService.uploadObjectToS3Bucket(fileKey, file);

    var timetableImport =
        TimetableImport.builder()
            .fileName(fileName)
            .fileKey(fileKey)
            .allPromotions(scope.allPromotions())
            .promotionIds(scope.promotionIds())
            .previewedAt(now)
            .createdBy(author)
            .build();
    var read = workbook.read(file);
    var issues = new ArrayList<>(read.issues());
    if (read.rows().isEmpty() && issues.isEmpty()) {
      issues.add(TimetableIssue.error(NO_SLOT, null, "Le fichier ne contient aucun créneau."));
    }
    var slots =
        read.rows().isEmpty() ? List.<EventSnapshot>of() : toSlots(read.rows(), scope, issues);
    if (!issues.isEmpty()) {
      return importRepository.save(
          timetableImport.toBuilder().status(INVALID).issues(issues).build());
    }

    var periodStart = read.rows().stream().map(TimetableRow::date).min(LocalDate::compareTo).get();
    var periodEnd = read.rows().stream().map(TimetableRow::date).max(LocalDate::compareTo).get();
    var plan = planner.planImport(slots, scope, periodStart, periodEnd, now, now);
    return importRepository.save(
        timetableImport.toBuilder()
            .status(
                switch (plan.status()) {
                  case BLOCKED -> BLOCKED;
                  case EMPTY -> EMPTY;
                  case READY -> READY;
                })
            .periodStart(periodStart)
            .periodEnd(periodEnd)
            .slots(slots)
            .changes(plan.changes())
            .issues(plan.issues())
            .diffHash(plan.fingerprint())
            .build());
  }

  /** The scope as it is now: the groups of a promotion may change between two computations. */
  public ImportScope getScope(TimetableImport timetableImport) {
    return getScope(
        timetableImport.isAllPromotions() ? List.of() : timetableImport.getPromotionIds());
  }

  private ImportScope getScope(List<String> promotionIds) {
    if (promotionIds == null || promotionIds.isEmpty()) {
      var groups = groupRepository.findAll();
      return new ImportScope(
          true,
          List.of(),
          groups.stream().map(TimetableImportService::promotionRef).collect(toSet()),
          groups.stream().collect(toMap(Group::getId, TimetableImportService::promotionRef)));
    }
    var promotions = promotionRepository.findAllById(promotionIds);
    var foundIds = promotions.stream().map(Promotion::getId).toList();
    promotionIds.stream()
        .filter(id -> !foundIds.contains(id))
        .findFirst()
        .ifPresent(
            id -> {
              throw new NotFoundException("Promotion with id #%s not found".formatted(id));
            });
    var groups = groupRepository.findAllByPromotionIdIn(foundIds);
    return new ImportScope(
        false,
        List.copyOf(foundIds),
        promotions.stream().map(Promotion::getRef).collect(toSet()),
        groups.stream().collect(toMap(Group::getId, TimetableImportService::promotionRef)));
  }

  private static String promotionRef(Group group) {
    return group.getPromotion() == null ? "" : group.getPromotion().getRef();
  }

  /** Checks the lines against the database, and two lines never describe the same slot. */
  private List<EventSnapshot> toSlots(
      List<TimetableRow> rows, ImportScope scope, List<TimetableIssue> issues) {
    var groups =
        byKey(groupRepository.findAllByRefIn(refs(rows, TimetableRow::groupRef)), Group::getRef);
    var courses =
        byKey(
            courseRepository.findAllByCodeIn(refs(rows, TimetableRow::courseCode)),
            Course::getCode);
    var planners =
        byKey(userRepository.findAllByRefIn(refs(rows, TimetableRow::plannerRef)), User::getRef);

    var slots = new ArrayList<EventSnapshot>();
    var lineByKey = new HashMap<SlotKey, Integer>();
    for (TimetableRow row : rows) {
      var errors = new ArrayList<String>();
      var group = groups.get(row.groupRef());
      if (!scope.promotionRefs().contains(row.promotionRef())) {
        errors.add(
            "la promotion « %s » n'est pas dans le périmètre de l'import"
                .formatted(row.promotionRef()));
      }
      if (group == null) {
        errors.add("le groupe « %s » n'existe pas".formatted(row.groupRef()));
      } else if (!row.promotionRef().equals(promotionRef(group))) {
        errors.add(
            "le groupe « %s » n'appartient pas à la promotion « %s »"
                .formatted(row.groupRef(), row.promotionRef()));
      }
      var course = row.courseCode() == null ? null : courses.get(row.courseCode());
      if (row.courseCode() != null && course == null) {
        errors.add("le cours « %s » n'existe pas".formatted(row.courseCode()));
      }
      var plannerUser = planners.get(row.plannerRef());
      if (plannerUser == null) {
        errors.add("le planner « %s » n'existe pas".formatted(row.plannerRef()));
      }
      if (!errors.isEmpty()) {
        issues.add(
            TimetableIssue.error(
                INVALID_ROW,
                row.line(),
                "Ligne " + row.line() + " : " + String.join(" ; ", errors) + "."));
        continue;
      }
      var slot = toSlot(row, group, course, plannerUser);
      var previousLine = lineByKey.putIfAbsent(SlotKey.of(slot), row.line());
      if (previousLine != null) {
        issues.add(
            TimetableIssue.error(
                DUPLICATE_SLOT,
                row.line(),
                "Lignes %d et %d : le groupe %s a deux créneaux qui commencent le %s."
                    .formatted(
                        previousLine,
                        row.line(),
                        row.groupRef(),
                        SLOT_START.format(slot.beginDatetime()))));
      }
      slots.add(slot);
    }
    return slots;
  }

  private static EventSnapshot toSlot(TimetableRow row, Group group, Course course, User planner) {
    var title =
        row.title() != null
            ? row.title()
            : "[%s] %s %s"
                .formatted(
                    group.getRef(),
                    row.room(),
                    course == null ? TYPE_LABELS.get(row.type()) : course.getCode());
    return new EventSnapshot(
        null,
        List.of(SnapshotGroup.of(group)),
        row.date().atTime(row.beginTime()).atZone(MADAGASCAR).toInstant(),
        row.date().atTime(row.endTime()).atZone(MADAGASCAR).toInstant(),
        row.type(),
        row.room(),
        IVANDRY,
        course == null ? null : course.getId(),
        course == null ? null : course.getCode(),
        planner.getId(),
        planner.getRef(),
        row.online(),
        title);
  }

  private static List<String> refs(
      Collection<TimetableRow> rows, Function<TimetableRow, String> ref) {
    return rows.stream().map(ref).filter(Objects::nonNull).distinct().toList();
  }

  private static <T> Map<String, T> byKey(List<T> entities, Function<T, String> key) {
    return entities.stream().collect(toMap(key, identity(), (first, second) -> first));
  }
}

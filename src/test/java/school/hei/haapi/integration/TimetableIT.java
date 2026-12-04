package school.hei.haapi.integration;

import static java.util.UUID.randomUUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static school.hei.haapi.endpoint.rest.model.TimetableImportStatus.BLOCKED;
import static school.hei.haapi.endpoint.rest.model.TimetableImportStatus.INVALID;
import static school.hei.haapi.endpoint.rest.model.TimetableImportStatus.READY;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.DUPLICATE_SLOT;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.PAST_SLOT_NOT_IN_CALENDAR;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.ROOM_OVERLAP;
import static school.hei.haapi.integration.conf.ApiAssertions.assertThrowsForbiddenException;
import static school.hei.haapi.integration.conf.FakeDataProvider.someUser;
import static school.hei.haapi.integration.conf.TestAuth.tokenFor;
import static school.hei.haapi.integration.conf.TimetableFiles.timetableFile;
import static school.hei.haapi.model.User.Role.MANAGER;
import static school.hei.haapi.model.User.Role.ORGANIZER;
import static school.hei.haapi.model.User.Role.STUDENT;
import static school.hei.haapi.model.User.Role.TEACHER;
import static school.hei.haapi.service.timetable.TimetableConflicts.MADAGASCAR;

import java.net.URI;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import school.hei.haapi.endpoint.rest.api.EventsApi;
import school.hei.haapi.endpoint.rest.client.ApiClient;
import school.hei.haapi.endpoint.rest.client.ApiException;
import school.hei.haapi.endpoint.rest.model.TimetableImport;
import school.hei.haapi.integration.conf.FacadeITMockedThirdParties;
import school.hei.haapi.integration.conf.TestFiles;
import school.hei.haapi.integration.conf.TestMocks;
import school.hei.haapi.integration.conf.TestUtils;
import school.hei.haapi.integration.conf.TimetableFiles.Line;
import school.hei.haapi.model.Course;
import school.hei.haapi.model.CycleLevel;
import school.hei.haapi.model.Event;
import school.hei.haapi.model.Group;
import school.hei.haapi.model.Promotion;
import school.hei.haapi.model.User;
import school.hei.haapi.repository.CourseRepository;
import school.hei.haapi.repository.EventRepository;
import school.hei.haapi.repository.GroupRepository;
import school.hei.haapi.repository.PromotionRepository;
import school.hei.haapi.repository.UserRepository;

class TimetableIT extends FacadeITMockedThirdParties {
  /** Each test works on its own week, far enough to never be in the past. */
  private static final AtomicInteger WEEKS = new AtomicInteger();

  @Autowired private UserRepository userRepository;
  @Autowired private PromotionRepository promotionRepository;
  @Autowired private GroupRepository groupRepository;
  @Autowired private CourseRepository courseRepository;
  @Autowired private EventRepository eventRepository;

  private String managerToken;
  private String organizerToken;
  private User planner;
  private Promotion promotionK;
  private Group k1;
  private Group k2;
  private Group n1;
  private Course course;
  private LocalDate monday;

  @BeforeEach
  void setUp() {
    managerToken =
        tokenFor(casdoorAuthServiceMock, userRepository.save(someUser("manager", MANAGER)));
    organizerToken =
        tokenFor(casdoorAuthServiceMock, userRepository.save(someUser("orga", ORGANIZER)));
    planner = userRepository.save(someUser("planner", TEACHER));
    promotionK = savePromotion("K");
    var promotionN = savePromotion("N");
    k1 = saveGroup("K1", promotionK);
    k2 = saveGroup("K2", promotionK);
    n1 = saveGroup("N1", promotionN);
    course =
        courseRepository.save(
            Course.builder()
                .code("PROG-" + randomUUID())
                .name("Programmation")
                .credits(3)
                .totalHours(40)
                .build());
    var today = LocalDate.now(MADAGASCAR);
    monday = today.plusDays(400L + 7L * WEEKS.incrementAndGet()).with(DayOfWeek.MONDAY);
  }

  @Test
  void manager_imports_a_preview_without_writing_the_calendar_ok() throws ApiException {
    var api = new EventsApi(anApiClient(managerToken));

    var preview =
        api.createTimetableImport(
            List.of(promotionK.getId()),
            timetableFile(List.of(lineOf(k1, 8, 10, "PI"), lineOf(k2, 8, 10, "NP"))));

    assertEquals(READY, preview.getStatus());
    assertEquals(2, preview.getSummary().getCreated());
    assertEquals(monday, preview.getPeriodStart());
    assertEquals(monday, preview.getPeriodEnd());
    assertEquals(READY, api.getTimetableImportById(preview.getId()).getStatus());
    assertTrue(eventsOfTheWeek().isEmpty());
  }

  @Test
  void lines_unknown_from_the_database_make_the_import_invalid() throws ApiException {
    var api = new EventsApi(anApiClient(managerToken));
    var unknownGroup =
        Line.course(
            monday, 8, 10, promotionK.getRef(), "NOPE", "PI", course.getCode(), planner.getRef());
    var outOfScope = lineOf(n1, 8, 10, "NP");
    var unknownCourse =
        Line.course(monday, 10, 12, promotionK.getRef(), k1.getRef(), "PI", "NOPE", "NOPE");
    var duplicate = lineOf(k2, 14, 16, "PI");

    var invalid =
        api.createTimetableImport(
            List.of(promotionK.getId()),
            timetableFile(List.of(unknownGroup, outOfScope, unknownCourse, duplicate, duplicate)));

    assertEquals(INVALID, invalid.getStatus());
    var messages = invalid.getIssues().stream().map(issue -> issue.getMessage()).toList();
    assertTrue(messages.get(0).contains("le groupe « NOPE » n'existe pas"));
    assertTrue(messages.get(1).contains("n'est pas dans le périmètre de l'import"));
    assertTrue(messages.get(2).contains("le cours « NOPE » n'existe pas"));
    assertTrue(messages.get(2).contains("le planner « NOPE » n'existe pas"));
    assertEquals(DUPLICATE_SLOT, invalid.getIssues().get(3).getCode());
  }

  @Test
  void past_line_absent_from_the_calendar_blocks_the_import() throws ApiException {
    var api = new EventsApi(anApiClient(managerToken));
    var yesterday = LocalDate.now(MADAGASCAR).minusDays(1);
    var past =
        Line.course(
            yesterday,
            8,
            10,
            promotionK.getRef(),
            k1.getRef(),
            "PI",
            course.getCode(),
            planner.getRef());

    var blocked =
        api.createTimetableImport(List.of(promotionK.getId()), timetableFile(List.of(past)));

    assertEquals(BLOCKED, blocked.getStatus());
    assertEquals(PAST_SLOT_NOT_IN_CALENDAR, blocked.getIssues().getFirst().getCode());
  }

  @Test
  void two_groups_in_the_same_room_block_the_import_but_algebre_is_shared() throws ApiException {
    var api = new EventsApi(anApiClient(managerToken));

    var blocked = importLines(api, lineOf(k1, 8, 10, "PI"), lineOf(k2, 9, 11, "PI"));
    var shared = importLines(api, lineOf(k1, 8, 10, "ALGEBRE"), lineOf(k2, 9, 11, "ALGEBRE"));

    assertEquals(BLOCKED, blocked.getStatus());
    assertEquals(ROOM_OVERLAP, blocked.getIssues().getFirst().getCode());
    assertEquals(READY, shared.getStatus());
  }

  @Test
  void organizer_downloads_the_template_and_the_source_file_ok() throws Exception {
    TestMocks.setUpS3Service(fileService);
    var api = new EventsApi(anApiClient(organizerToken));
    var preview = importLines(api, lineOf(k1, 8, 10, "PI"));

    var template =
        TestFiles.requestFile(
            URI.create("http://localhost:%d/timetable/template".formatted(localPort)),
            organizerToken);
    var file = api.getTimetableImportFile(preview.getId());

    assertEquals(200, template.statusCode());
    assertTrue(template.body().length > 0);
    assertEquals("https://bucket.example.com/signed", file.getUrl());
    assertFalse(api.getTimetableImports(1, 10).isEmpty());
  }

  @Test
  void student_and_teacher_cannot_use_the_timetable() {
    var student = userRepository.save(someUser("student", STUDENT));
    var studentApi = new EventsApi(anApiClient(tokenFor(casdoorAuthServiceMock, student)));
    var teacherApi = new EventsApi(anApiClient(tokenFor(casdoorAuthServiceMock, planner)));

    assertThrowsForbiddenException(() -> studentApi.getTimetableImports(1, 10));
    assertThrowsForbiddenException(
        () -> teacherApi.createTimetableImport(List.of(), timetableFile(List.of())));
  }

  private TimetableImport importLines(EventsApi api, Line... lines) throws ApiException {
    return api.createTimetableImport(List.of(promotionK.getId()), timetableFile(List.of(lines)));
  }

  private Line lineOf(Group group, int beginHour, int endHour, String room) {
    return Line.course(
        monday,
        beginHour,
        endHour,
        group.getPromotion().getRef(),
        group.getRef(),
        room,
        course.getCode(),
        planner.getRef());
  }

  private Instant at(int hour) {
    return monday.atTime(hour, 0).atZone(MADAGASCAR).toInstant();
  }

  private List<Event> eventsOfTheWeek() {
    return eventRepository
        .findAllByBeginDatetimeGreaterThanEqualAndBeginDatetimeLessThan(
            at(0), at(0).plusSeconds(7 * 86_400))
        .stream()
        .filter(
            event ->
                event.getGroups().stream()
                    .anyMatch(
                        group ->
                            group.getPromotion() != null
                                && group.getPromotion().getId().equals(promotionK.getId())))
        .toList();
  }

  private Promotion savePromotion(String name) {
    return promotionRepository.save(
        Promotion.builder()
            .name("Promotion " + name)
            .ref(name + "-" + randomUUID())
            .startDatetime(Instant.now())
            .cycleLevel(CycleLevel.BACHELOR)
            .build());
  }

  private Group saveGroup(String name, Promotion promotion) {
    return groupRepository.save(
        Group.builder().name(name).ref(name + "-" + randomUUID()).promotion(promotion).build());
  }

  private ApiClient anApiClient(String token) {
    return TestUtils.anApiClient(token, localPort);
  }
}

package school.hei.haapi.unit.timetable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static school.hei.haapi.endpoint.rest.model.EventType.SEMINAR;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.INVALID_ROW;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.INVALID_TEMPLATE;
import static school.hei.haapi.integration.conf.TimetableFiles.timetableFile;
import static school.hei.haapi.model.Event.RoomName.ALGEBRE;
import static school.hei.haapi.model.Event.RoomName.PI;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import school.hei.haapi.integration.conf.TimetableFiles;
import school.hei.haapi.integration.conf.TimetableFiles.Line;
import school.hei.haapi.service.timetable.TimetableWorkbook;

class TimetableWorkbookTest {
  private static final LocalDate MONDAY = LocalDate.of(2026, 11, 30);
  private final TimetableWorkbook subject = new TimetableWorkbook();

  private static Line aCourse() {
    return Line.course(MONDAY, 8, 10, "K", "K1", "PI", "PROG1", "TCR21001").withDay("Lundi");
  }

  @Test
  void reads_a_valid_line() {
    var result = subject.read(timetableFile(List.of(aCourse().withOnline("oui"))));

    assertTrue(result.issues().isEmpty());
    var row = result.rows().getFirst();
    assertEquals(2, row.line());
    assertEquals(MONDAY, row.date());
    assertEquals(LocalTime.of(8, 0), row.beginTime());
    assertEquals(LocalTime.of(10, 0), row.endTime());
    assertEquals(PI, row.room());
    assertEquals("K1", row.groupRef());
    assertTrue(row.online());
  }

  @Test
  void accepts_accents_and_case_in_types_and_rooms() {
    var result =
        subject.read(
            timetableFile(List.of(aCourse().withType("séminaire", "").withRoom("Algèbre"))));

    assertTrue(result.issues().isEmpty());
    assertEquals(SEMINAR, result.rows().getFirst().type());
    assertEquals(ALGEBRE, result.rows().getFirst().room());
  }

  @Test
  void stops_at_the_first_empty_line() {
    var file = timetableFile(List.of(aCourse(), emptyLine(), aCourse()));

    var result = subject.read(file);

    assertEquals(1, result.rows().size());
    assertTrue(result.issues().isEmpty());
  }

  @Test
  void line_partially_filled_is_an_error() {
    var forgottenDate =
        new Line(
            null,
            "",
            LocalTime.of(8, 0),
            LocalTime.of(10, 0),
            "Cours",
            "K",
            "K1",
            "PI",
            "PROG1",
            "TCR21001",
            "",
            "");

    var issue = subject.read(timetableFile(List.of(forgottenDate))).issues().getFirst();

    assertEquals(INVALID_ROW, issue.code());
    assertEquals(2, issue.line());
    assertTrue(issue.message().contains("la date est obligatoire"));
  }

  @Test
  void collects_every_error_of_every_line() {
    var endBeforeBegin = Line.course(MONDAY, 10, 8, "K", "K1", "PI", "PROG1", "TCR21001");
    var wrongDay = aCourse().withDay("Mardi");
    var examWithoutCourse = aCourse().withType("Examen", "");
    var unknownRoom = aCourse().withRoom("Amphi");
    var unknownType = aCourse().withType("Atelier", "PROG1");
    var badOnline = aCourse().withOnline("peut-être");

    var issues =
        subject
            .read(
                timetableFile(
                    List.of(
                        endBeforeBegin,
                        wrongDay,
                        examWithoutCourse,
                        unknownRoom,
                        unknownType,
                        badOnline)))
            .issues();

    assertEquals(6, issues.size());
    assertTrue(issues.get(0).message().contains("l'heure de fin doit être après"));
    assertTrue(issues.get(1).message().contains("ne correspond pas à la date 30/11/2026"));
    assertTrue(issues.get(2).message().contains("le cours est obligatoire"));
    assertTrue(issues.get(3).message().contains("« Amphi » n'est pas une valeur de salle"));
    assertTrue(issues.get(4).message().contains("« Atelier » n'est pas une valeur de type"));
    assertTrue(issues.get(5).message().contains("« En ligne » doit valoir oui ou non"));
  }

  @Test
  void seminar_without_course_is_valid() {
    var result = subject.read(timetableFile(List.of(aCourse().withType("Séminaire", ""))));

    assertTrue(result.issues().isEmpty());
  }

  @Test
  void unknown_sheet_or_missing_columns_is_not_the_template() {
    var wrongSheet = subject.read(timetableFile("Feuil1", TimetableFiles.HEADERS, List.of()));
    var missingPlanner =
        subject.read(
            timetableFile(
                "Créneaux",
                TimetableFiles.HEADERS.stream().filter(h -> !h.equals("Planner")).toList(),
                List.of()));

    assertEquals(INVALID_TEMPLATE, wrongSheet.issues().getFirst().code());
    assertTrue(missingPlanner.issues().getFirst().message().contains("« Planner »"));
  }

  @Test
  void a_file_that_is_not_a_workbook_is_refused() throws IOException {
    File text = File.createTempFile("edt", ".xlsx");
    Files.writeString(text.toPath(), "pas un classeur");

    assertEquals(INVALID_TEMPLATE, subject.read(text).issues().getFirst().code());
  }

  @Test
  void generated_template_is_readable_and_empty() throws IOException {
    File template = File.createTempFile("template", ".xlsx");
    Files.write(template.toPath(), subject.template());

    var result = subject.read(template);

    assertTrue(result.rows().isEmpty());
    assertFalse(result.issues().stream().anyMatch(issue -> issue.code() == INVALID_TEMPLATE));
  }

  private static Line emptyLine() {
    return new Line(null, "", null, null, "", "", "", "", "", "", "", "");
  }
}

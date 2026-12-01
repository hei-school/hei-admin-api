package school.hei.haapi.integration.conf;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Writes timetable xlsx files in the format of the import template. */
public final class TimetableFiles {
  public static final List<String> HEADERS =
      List.of(
          "N°",
          "Date",
          "Jour",
          "Heure début",
          "Heure fin",
          "Durée (h)",
          "Type",
          "Promotion",
          "Groupe",
          "Salle",
          "Cours",
          "Planner",
          "En ligne",
          "Titre");

  private TimetableFiles() {}

  /** A line of the template: dates and times are written as Excel numbers, like Excel does. */
  public record Line(
      LocalDate date,
      String day,
      LocalTime begin,
      LocalTime end,
      String type,
      String promotion,
      String group,
      String room,
      String course,
      String planner,
      String online,
      String title) {

    public static Line course(
        LocalDate date,
        int beginHour,
        int endHour,
        String promotion,
        String group,
        String room,
        String course,
        String planner) {
      return new Line(
          date,
          "",
          LocalTime.of(beginHour, 0),
          LocalTime.of(endHour, 0),
          "Cours",
          promotion,
          group,
          room,
          course,
          planner,
          "non",
          "");
    }

    public Line withRoom(String newRoom) {
      return new Line(
          date, day, begin, end, type, promotion, group, newRoom, course, planner, online, title);
    }

    public Line withType(String newType, String newCourse) {
      return new Line(
          date, day, begin, end, newType, promotion, group, room, newCourse, planner, online,
          title);
    }

    public Line withDay(String newDay) {
      return new Line(
          date, newDay, begin, end, type, promotion, group, room, course, planner, online, title);
    }

    public Line withOnline(String newOnline) {
      return new Line(
          date, day, begin, end, type, promotion, group, room, course, planner, newOnline, title);
    }
  }

  public static File timetableFile(List<Line> lines) {
    return timetableFile("Créneaux", HEADERS, lines);
  }

  public static File timetableFile(String sheetName, List<String> headers, List<Line> lines) {
    try (var workbook = new XSSFWorkbook()) {
      var sheet = workbook.createSheet(sheetName);
      var header = sheet.createRow(0);
      for (int column = 0; column < headers.size(); column++) {
        header.createCell(column).setCellValue(headers.get(column));
      }
      for (int index = 0; index < lines.size(); index++) {
        var line = lines.get(index);
        var row = sheet.createRow(index + 1);
        row.createCell(0).setCellValue(index + 1);
        if (line.date() != null) {
          row.createCell(1).setCellValue(DateUtil.getExcelDate(line.date()));
        }
        row.createCell(2).setCellValue(line.day());
        if (line.begin() != null) {
          row.createCell(3).setCellValue(line.begin().toSecondOfDay() / 86_400d);
        }
        if (line.end() != null) {
          row.createCell(4).setCellValue(line.end().toSecondOfDay() / 86_400d);
        }
        row.createCell(6).setCellValue(line.type());
        row.createCell(7).setCellValue(line.promotion());
        row.createCell(8).setCellValue(line.group());
        row.createCell(9).setCellValue(line.room());
        row.createCell(10).setCellValue(line.course());
        row.createCell(11).setCellValue(line.planner());
        row.createCell(12).setCellValue(line.online());
        row.createCell(13).setCellValue(line.title());
      }
      var file = File.createTempFile("edt", ".xlsx");
      try (var output = new FileOutputStream(file)) {
        workbook.write(output);
      }
      return file;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}

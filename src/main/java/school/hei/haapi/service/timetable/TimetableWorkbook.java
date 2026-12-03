package school.hei.haapi.service.timetable;

import static org.apache.poi.ss.usermodel.CellType.BLANK;
import static org.apache.poi.ss.usermodel.CellType.BOOLEAN;
import static org.apache.poi.ss.usermodel.CellType.FORMULA;
import static org.apache.poi.ss.usermodel.CellType.NUMERIC;
import static org.apache.poi.ss.usermodel.CellType.STRING;
import static org.apache.poi.ss.usermodel.Row.MissingCellPolicy.RETURN_BLANK_AS_NULL;
import static school.hei.haapi.endpoint.rest.model.EventType.COURSE;
import static school.hei.haapi.endpoint.rest.model.EventType.EXAM;
import static school.hei.haapi.endpoint.rest.model.EventType.INTEGRATION;
import static school.hei.haapi.endpoint.rest.model.EventType.OTHER;
import static school.hei.haapi.endpoint.rest.model.EventType.SEMINAR;
import static school.hei.haapi.endpoint.rest.model.EventType.SUPPORT_SESSION;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.INVALID_ROW;
import static school.hei.haapi.endpoint.rest.model.TimetableIssueCode.INVALID_TEMPLATE;
import static school.hei.haapi.model.Event.RoomName.ALGEBRE;
import static school.hei.haapi.model.Event.RoomName.B;
import static school.hei.haapi.model.Event.RoomName.NP;
import static school.hei.haapi.model.Event.RoomName.PI;
import static school.hei.haapi.model.Event.RoomName.SIGMA;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import school.hei.haapi.endpoint.rest.model.EventType;
import school.hei.haapi.model.Event.RoomName;
import school.hei.haapi.model.exception.ApiException;
import school.hei.haapi.model.timetable.TimetableIssue;

/** Reads the timetable xlsx template, and generates it empty. */
@Component
public class TimetableWorkbook {
  public static final String SHEET_NAME = "Créneaux";
  private static final int MAX_TEMPLATE_ROWS = 2000;
  private static final DateTimeFormatter TEXT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
  private static final DateTimeFormatter TEXT_TIME = DateTimeFormatter.ofPattern("H:mm");

  enum Column {
    NUMBER("N°", false),
    DATE("Date", true),
    DAY("Jour", false),
    BEGIN("Heure début", true),
    END("Heure fin", true),
    DURATION("Durée (h)", false),
    TYPE("Type", true),
    PROMOTION("Promotion", true),
    GROUP("Groupe", true),
    ROOM("Salle", true),
    COURSE("Cours", true),
    PLANNER("Planner", true),
    ONLINE("En ligne", true),
    TITLE("Titre", false);

    final String header;
    final boolean required;

    Column(String header, boolean required) {
      this.header = header;
      this.required = required;
    }
  }

  /** Columns whose content makes a line a slot: the number and the duration are only helpers. */
  private static final EnumSet<Column> CONTENT_COLUMNS =
      EnumSet.complementOf(EnumSet.of(Column.NUMBER, Column.DURATION));

  private static final Map<String, EventType> TYPES =
      Map.of(
          "cours", COURSE,
          "examen", EXAM,
          "seminaire", SEMINAR,
          "integration", INTEGRATION,
          "seance de soutien", SUPPORT_SESSION,
          "autre", OTHER);

  private static final Map<String, RoomName> ROOMS =
      Map.of("pi", PI, "sigma", SIGMA, "np", NP, "b", B, "algebre", ALGEBRE);

  private static final Map<String, DayOfWeek> DAYS =
      Map.of(
          "lundi", DayOfWeek.MONDAY,
          "mardi", DayOfWeek.TUESDAY,
          "mercredi", DayOfWeek.WEDNESDAY,
          "jeudi", DayOfWeek.THURSDAY,
          "vendredi", DayOfWeek.FRIDAY,
          "samedi", DayOfWeek.SATURDAY,
          "dimanche", DayOfWeek.SUNDAY);

  public record ReadResult(List<TimetableRow> rows, List<TimetableIssue> issues) {}

  public ReadResult read(File file) {
    Workbook workbook;
    try {
      workbook = WorkbookFactory.create(file);
    } catch (IOException | IllegalArgumentException | EncryptedDocumentException e) {
      return invalidTemplate("Le fichier n'est pas un classeur Excel lisible.");
    }
    try (workbook) {
      return read(workbook);
    } catch (IOException e) {
      throw new ApiException(ApiException.ExceptionType.SERVER_EXCEPTION, e);
    }
  }

  private ReadResult read(Workbook workbook) {
    Sheet sheet = workbook.getSheet(SHEET_NAME);
    if (sheet == null) {
      return invalidTemplate("La feuille « " + SHEET_NAME + " » est introuvable.");
    }
    Map<Column, Integer> columns = readHeader(sheet.getRow(0));
    List<String> missing =
        Arrays.stream(Column.values())
            .filter(column -> column.required && !columns.containsKey(column))
            .map(column -> "« " + column.header + " »")
            .toList();
    if (!missing.isEmpty()) {
      return invalidTemplate("Colonnes manquantes : " + String.join(", ", missing) + ".");
    }

    var rows = new ArrayList<TimetableRow>();
    var issues = new ArrayList<TimetableIssue>();
    for (int index = 1; index <= sheet.getLastRowNum(); index++) {
      var cells = readCells(sheet.getRow(index), columns);
      if (CONTENT_COLUMNS.stream().allMatch(column -> cells.getOrDefault(column, "").isEmpty())) {
        break;
      }
      int line = index + 1;
      var errors = new ArrayList<String>();
      var row = toRow(line, sheet.getRow(index), columns, cells, errors);
      if (errors.isEmpty()) {
        rows.add(row);
      } else {
        issues.add(
            TimetableIssue.error(
                INVALID_ROW, line, "Ligne " + line + " : " + String.join(" ; ", errors) + "."));
      }
    }
    return new ReadResult(rows, issues);
  }

  private static ReadResult invalidTemplate(String message) {
    return new ReadResult(
        List.of(),
        List.of(TimetableIssue.error(INVALID_TEMPLATE, null, "Template non reconnu. " + message)));
  }

  private static Map<Column, Integer> readHeader(Row header) {
    var columns = new HashMap<Column, Integer>();
    if (header == null) {
      return columns;
    }
    for (Cell cell : header) {
      var text = normalize(text(cell));
      Arrays.stream(Column.values())
          .filter(column -> normalize(column.header).equals(text))
          .findFirst()
          .ifPresent(column -> columns.putIfAbsent(column, cell.getColumnIndex()));
    }
    return columns;
  }

  private static Map<Column, String> readCells(Row row, Map<Column, Integer> columns) {
    var cells = new HashMap<Column, String>();
    if (row != null) {
      columns.forEach(
          (column, index) -> cells.put(column, text(row.getCell(index, RETURN_BLANK_AS_NULL))));
    }
    return cells;
  }

  private TimetableRow toRow(
      int line,
      Row row,
      Map<Column, Integer> columns,
      Map<Column, String> cells,
      List<String> errors) {
    LocalDate date = readDate(row.getCell(columns.get(Column.DATE)), errors);
    LocalTime begin = readTime(row.getCell(columns.get(Column.BEGIN)), "heure de début", errors);
    LocalTime end = readTime(row.getCell(columns.get(Column.END)), "heure de fin", errors);
    if (begin != null && end != null && !end.isAfter(begin)) {
      errors.add("l'heure de fin doit être après l'heure de début, le même jour");
    }
    var day = cells.getOrDefault(Column.DAY, "");
    if (date != null && !day.isEmpty() && DAYS.get(normalize(day)) != date.getDayOfWeek()) {
      errors.add("le jour « " + day + " » ne correspond pas à la date " + date.format(TEXT_DATE));
    }

    EventType type = lookup(TYPES, cells.get(Column.TYPE), "type", errors);
    RoomName room = lookup(ROOMS, cells.get(Column.ROOM), "salle", errors);
    String promotion = required(cells.get(Column.PROMOTION), "promotion", errors);
    String group = required(cells.get(Column.GROUP), "groupe", errors);
    String planner = required(cells.get(Column.PLANNER), "planner", errors);
    String course = cells.get(Column.COURSE);
    if (course.isEmpty() && (type == COURSE || type == EXAM || type == SUPPORT_SESSION)) {
      errors.add("le cours est obligatoire pour ce type de créneau");
    }
    boolean online = readOnline(cells.get(Column.ONLINE), errors);

    return new TimetableRow(
        line,
        date,
        begin,
        end,
        type,
        promotion,
        group,
        room,
        course.isEmpty() ? null : course,
        planner,
        online,
        cells.getOrDefault(Column.TITLE, "").isEmpty() ? null : cells.get(Column.TITLE));
  }

  private static LocalDate readDate(Cell cell, List<String> errors) {
    try {
      if (cell != null && valueType(cell) == NUMERIC) {
        return DateUtil.getLocalDateTime(cell.getNumericCellValue()).toLocalDate();
      }
      var value = text(cell);
      if (!value.isEmpty()) {
        return LocalDate.parse(value, TEXT_DATE);
      }
      errors.add("la date est obligatoire");
    } catch (DateTimeParseException | IllegalStateException e) {
      errors.add("la date « " + text(cell) + " » n'est pas une date valide");
    }
    return null;
  }

  private static LocalTime readTime(Cell cell, String label, List<String> errors) {
    try {
      if (cell != null && valueType(cell) == NUMERIC) {
        double dayFraction = cell.getNumericCellValue() % 1;
        long minutes = Math.round(dayFraction * 24 * 60) % (24 * 60);
        return LocalTime.of((int) minutes / 60, (int) minutes % 60);
      }
      var value = text(cell);
      if (!value.isEmpty()) {
        return LocalTime.parse(value.replace('h', ':'), TEXT_TIME);
      }
      errors.add("l'" + label + " est obligatoire");
    } catch (DateTimeParseException | IllegalStateException e) {
      errors.add("l'" + label + " « " + text(cell) + " » n'est pas une heure valide");
    }
    return null;
  }

  private static boolean readOnline(String value, List<String> errors) {
    return switch (normalize(value)) {
      case "", "non" -> false;
      case "oui" -> true;
      default -> {
        errors.add("« En ligne » doit valoir oui ou non");
        yield false;
      }
    };
  }

  private static <T> T lookup(
      Map<String, T> values, String value, String label, List<String> errors) {
    if (value.isEmpty()) {
      errors.add("le champ « " + label + " » est obligatoire");
      return null;
    }
    var found = values.get(normalize(value));
    if (found == null) {
      errors.add("« " + value + " » n'est pas une valeur de " + label + " valide");
    }
    return found;
  }

  private static String required(String value, String label, List<String> errors) {
    if (value.isEmpty()) {
      errors.add("le champ « " + label + " » est obligatoire");
      return null;
    }
    return value;
  }

  private static CellType valueType(Cell cell) {
    return cell.getCellType() == FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
  }

  private static String text(Cell cell) {
    if (cell == null) {
      return "";
    }
    CellType type = valueType(cell);
    if (type == STRING) {
      return cell.getStringCellValue().trim();
    }
    if (type == NUMERIC) {
      double value = cell.getNumericCellValue();
      return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }
    if (type == BOOLEAN) {
      return cell.getBooleanCellValue() ? "oui" : "non";
    }
    return type == BLANK ? "" : cell.toString().trim();
  }

  static String normalize(String value) {
    return Normalizer.normalize(Optional.ofNullable(value).orElse(""), Normalizer.Form.NFD)
        .replaceAll("\\p{M}", "")
        .replaceAll("\\s+", " ")
        .trim()
        .toLowerCase(Locale.ROOT);
  }

  public byte[] template() {
    try (var workbook = new XSSFWorkbook();
        var output = new ByteArrayOutputStream()) {
      var sheet = workbook.createSheet(SHEET_NAME);
      var header = sheet.createRow(0);
      var headerStyle = workbook.createCellStyle();
      var bold = workbook.createFont();
      bold.setBold(true);
      headerStyle.setFont(bold);
      for (Column column : Column.values()) {
        var cell = header.createCell(column.ordinal());
        cell.setCellValue(column.header);
        cell.setCellStyle(headerStyle);
        sheet.setColumnWidth(column.ordinal(), 16 * 256);
      }
      var format = workbook.createDataFormat();
      var dateStyle = workbook.createCellStyle();
      dateStyle.setDataFormat(format.getFormat("dd/mm/yyyy"));
      var timeStyle = workbook.createCellStyle();
      timeStyle.setDataFormat(format.getFormat("hh:mm"));
      sheet.setDefaultColumnStyle(Column.DATE.ordinal(), dateStyle);
      sheet.setDefaultColumnStyle(Column.BEGIN.ordinal(), timeStyle);
      sheet.setDefaultColumnStyle(Column.END.ordinal(), timeStyle);
      addChoices(
          sheet,
          Column.TYPE,
          "Cours",
          "Examen",
          "Séminaire",
          "Intégration",
          "Séance de soutien",
          "Autre");
      addChoices(sheet, Column.ROOM, "PI", "SIGMA", "NP", "B", "ALGEBRE");
      addChoices(sheet, Column.ONLINE, "oui", "non");
      sheet.createFreezePane(0, 1);
      workbook.write(output);
      return output.toByteArray();
    } catch (IOException e) {
      throw new ApiException(ApiException.ExceptionType.SERVER_EXCEPTION, e);
    }
  }

  private static void addChoices(Sheet sheet, Column column, String... choices) {
    var helper = sheet.getDataValidationHelper();
    var validation =
        helper.createValidation(
            helper.createExplicitListConstraint(choices),
            new CellRangeAddressList(1, MAX_TEMPLATE_ROWS, column.ordinal(), column.ordinal()));
    validation.setShowErrorBox(true);
    sheet.addValidationData(validation);
  }
}

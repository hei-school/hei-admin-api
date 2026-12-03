package school.hei.haapi.endpoint.rest.controller;

import static org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import school.hei.haapi.endpoint.rest.mapper.TimetableMapper;
import school.hei.haapi.endpoint.rest.model.TimetableImport;
import school.hei.haapi.endpoint.rest.model.TimetableImportFile;
import school.hei.haapi.endpoint.rest.security.AuthProvider;
import school.hei.haapi.endpoint.rest.validator.TimetableValidator;
import school.hei.haapi.model.BoundedPageSize;
import school.hei.haapi.model.PageFromOne;
import school.hei.haapi.model.pagination.PaginationFromPageAndPageSize;
import school.hei.haapi.service.timetable.TimetableImportService;
import school.hei.haapi.service.timetable.TimetableWorkbook;

@RestController
@RequiredArgsConstructor
public class TimetableController {
  private static final String XLSX =
      "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

  private final TimetableImportService importService;
  private final TimetableWorkbook workbook;
  private final TimetableMapper mapper;
  private final TimetableValidator validator;
  private final PaginationFromPageAndPageSize paginationFromPageAndPageSize;

  @GetMapping(value = "/timetable/template", produces = XLSX)
  public byte[] getTimetableTemplate() {
    return workbook.template();
  }

  @GetMapping("/timetable/imports")
  public List<TimetableImport> getTimetableImports(
      @RequestParam(required = false) PageFromOne page,
      @RequestParam(name = "page_size", required = false) BoundedPageSize pageSize) {
    return importService.getImports(paginationFromPageAndPageSize.apply(page, pageSize)).stream()
        .map(mapper::toRest)
        .toList();
  }

  @PostMapping(value = "/timetable/imports", consumes = MULTIPART_FORM_DATA_VALUE)
  public TimetableImport createTimetableImport(
      @RequestPart(name = "file_to_upload") MultipartFile file,
      @RequestParam(name = "promotion_ids", required = false, defaultValue = "")
          List<String> promotionIds) {
    validator.validateUpload(file);
    return mapper.toRest(
        importService.createImport(file, promotionIds, AuthProvider.getPrincipal().getUser()));
  }

  @GetMapping("/timetable/imports/{import_id}")
  public TimetableImport getTimetableImportById(@PathVariable(name = "import_id") String importId) {
    return mapper.toRest(importService.getById(importId));
  }

  @GetMapping("/timetable/imports/{import_id}/file")
  public TimetableImportFile getTimetableImportFile(
      @PathVariable(name = "import_id") String importId) {
    return mapper.toRestFile(importService.getById(importId), importService.getFileUrl(importId));
  }
}

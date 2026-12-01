package school.hei.haapi.endpoint.rest.controller;

import static org.springframework.http.HttpStatus.ACCEPTED;
import static org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import school.hei.haapi.endpoint.rest.mapper.TimetableMapper;
import school.hei.haapi.endpoint.rest.model.CreateTimetableRollback;
import school.hei.haapi.endpoint.rest.model.TimetableChange;
import school.hei.haapi.endpoint.rest.model.TimetableImport;
import school.hei.haapi.endpoint.rest.model.TimetableImportFile;
import school.hei.haapi.endpoint.rest.model.TimetableRollbackPreview;
import school.hei.haapi.endpoint.rest.model.TimetableVersion;
import school.hei.haapi.endpoint.rest.security.AuthProvider;
import school.hei.haapi.endpoint.rest.validator.TimetableValidator;
import school.hei.haapi.model.BoundedPageSize;
import school.hei.haapi.model.PageFromOne;
import school.hei.haapi.model.pagination.PaginationFromPageAndPageSize;
import school.hei.haapi.model.timetable.TimetableVersionChange;
import school.hei.haapi.service.timetable.TimetableImportService;
import school.hei.haapi.service.timetable.TimetablePublicationService;
import school.hei.haapi.service.timetable.TimetableVersionService;
import school.hei.haapi.service.timetable.TimetableWorkbook;

@RestController
@RequiredArgsConstructor
public class TimetableController {
  private static final String XLSX =
      "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

  private final TimetableImportService importService;
  private final TimetablePublicationService publicationService;
  private final TimetableVersionService versionService;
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

  @PostMapping("/timetable/imports/{import_id}/publication")
  @ResponseStatus(ACCEPTED)
  public TimetableVersion publishTimetableImport(
      @PathVariable(name = "import_id") String importId) {
    var version =
        publicationService.requestPublication(importId, AuthProvider.getPrincipal().getUser());
    return mapper.toRest(version, versionService.getSummary(version.getId()));
  }

  @GetMapping("/timetable/versions")
  public List<TimetableVersion> getTimetableVersions(
      @RequestParam(required = false) PageFromOne page,
      @RequestParam(name = "page_size", required = false) BoundedPageSize pageSize) {
    return versionService.getVersions(paginationFromPageAndPageSize.apply(page, pageSize)).stream()
        .map(version -> mapper.toRest(version, versionService.getSummary(version.getId())))
        .toList();
  }

  @GetMapping("/timetable/versions/{version_id}")
  public TimetableVersion getTimetableVersionById(
      @PathVariable(name = "version_id") String versionId) {
    return mapper.toRest(versionService.getById(versionId), versionService.getSummary(versionId));
  }

  @GetMapping("/timetable/versions/{version_id}/changes")
  public List<TimetableChange> getTimetableVersionChanges(
      @PathVariable(name = "version_id") String versionId,
      @RequestParam(required = false) PageFromOne page,
      @RequestParam(name = "page_size", required = false) BoundedPageSize pageSize) {
    return mapper.toRestChanges(
        versionService
            .getChanges(versionId, paginationFromPageAndPageSize.apply(page, pageSize))
            .stream()
            .map(TimetableVersionChange::toPlannedChange)
            .toList());
  }

  @GetMapping("/timetable/rollback_preview")
  public TimetableRollbackPreview getTimetableRollbackPreview(
      @RequestParam(name = "target_version") Integer targetVersion) {
    return mapper.toRest(targetVersion, publicationService.previewRollback(targetVersion));
  }

  @PostMapping("/timetable/rollbacks")
  @ResponseStatus(ACCEPTED)
  public TimetableVersion createTimetableRollback(@RequestBody CreateTimetableRollback rollback) {
    validator.validateRollback(rollback);
    var version =
        publicationService.requestRollback(
            rollback.getTargetVersion(),
            rollback.getPreviewHash(),
            AuthProvider.getPrincipal().getUser());
    return mapper.toRest(version, versionService.getSummary(version.getId()));
  }
}

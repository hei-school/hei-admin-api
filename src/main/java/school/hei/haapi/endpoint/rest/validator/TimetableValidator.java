package school.hei.haapi.endpoint.rest.validator;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import school.hei.haapi.endpoint.rest.model.CreateTimetableRollback;
import school.hei.haapi.model.exception.BadRequestException;

@Component
public class TimetableValidator {
  public void validateUpload(MultipartFile file) {
    if (file == null || file.isEmpty()) {
      throw new BadRequestException("The timetable xlsx file is mandatory");
    }
  }

  public void validateRollback(CreateTimetableRollback rollback) {
    if (rollback.getTargetVersion() == null || rollback.getTargetVersion() < 0) {
      throw new BadRequestException("Target version must be positive or zero");
    }
    if (rollback.getPreviewHash() == null || rollback.getPreviewHash().isBlank()) {
      throw new BadRequestException("Preview hash is mandatory");
    }
  }
}

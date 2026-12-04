package school.hei.haapi.endpoint.rest.validator;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import school.hei.haapi.model.exception.BadRequestException;

@Component
public class TimetableValidator {
  public void validateUpload(MultipartFile file) {
    if (file == null || file.isEmpty()) {
      throw new BadRequestException("The timetable xlsx file is mandatory");
    }
  }
}

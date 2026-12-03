package school.hei.haapi.service.event;

import java.util.function.Consumer;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;
import school.hei.haapi.endpoint.event.model.TimetablePublicationRequested;
import school.hei.haapi.service.timetable.TimetablePublicationService;

@Service
@AllArgsConstructor
public class TimetablePublicationRequestedService
    implements Consumer<TimetablePublicationRequested> {
  private final TimetablePublicationService publicationService;

  @Override
  public void accept(TimetablePublicationRequested event) {
    publicationService.publish(event.getVersionId());
  }
}

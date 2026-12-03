package school.hei.haapi.repository.timetable;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import school.hei.haapi.endpoint.rest.model.TimetableVersionStatus;
import school.hei.haapi.endpoint.rest.model.TimetableVersionType;
import school.hei.haapi.model.timetable.TimetableVersion;

@Repository
public interface TimetableVersionRepository extends JpaRepository<TimetableVersion, String> {
  List<TimetableVersion> findAllByOrderByCreatedAtDesc(Pageable pageable);

  Optional<TimetableVersion> findByStatus(TimetableVersionStatus status);

  List<TimetableVersion> findAllByTypeAndStatus(
      TimetableVersionType type, TimetableVersionStatus status);

  @Query("SELECT COALESCE(MAX(v.number), 0) FROM TimetableVersion v")
  int findLastNumber();

  boolean existsByNumber(Integer number);
}

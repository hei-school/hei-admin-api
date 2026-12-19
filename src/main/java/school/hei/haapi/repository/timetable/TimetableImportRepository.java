package school.hei.haapi.repository.timetable;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import school.hei.haapi.model.timetable.TimetableImport;

@Repository
public interface TimetableImportRepository extends JpaRepository<TimetableImport, String> {
  List<TimetableImport> findAllByOrderByCreatedAtDesc(Pageable pageable);
}

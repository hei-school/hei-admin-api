package school.hei.haapi.repository.timetable;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import school.hei.haapi.endpoint.rest.model.TimetableChangeOperation;
import school.hei.haapi.model.timetable.TimetableVersionChange;

@Repository
public interface TimetableVersionChangeRepository
    extends JpaRepository<TimetableVersionChange, String> {
  List<TimetableVersionChange> findAllByVersionIdOrderByPosition(
      String versionId, Pageable pageable);

  @Query(
      """
      SELECT c.operation AS operation, c.applied AS applied, COUNT(c) AS total
      FROM TimetableVersionChange c WHERE c.version.id = :versionId
      GROUP BY c.operation, c.applied
      """)
  List<ChangeCount> countByVersionId(String versionId);

  interface ChangeCount {
    TimetableChangeOperation getOperation();

    boolean getApplied();

    long getTotal();
  }

  /** Applied changes published after a version, oldest first. */
  @Query(
      """
      SELECT c FROM TimetableVersionChange c
      WHERE c.applied = true AND c.version.number > :versionNumber
      ORDER BY c.version.number ASC, c.position ASC
      """)
  List<TimetableVersionChange> findAllAppliedAfterVersion(int versionNumber);
}

package school.hei.haapi.service.timetable;

import jakarta.persistence.EntityManager;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Serializes every write that the timetable history must see in order: publications, rollbacks and
 * manual edits of events. The lock is released at the end of the current transaction.
 */
@Component
@AllArgsConstructor
public class TimetableLock {
  private static final long TIMETABLE_LOCK_KEY = 4_861_729_301L;

  private final EntityManager entityManager;

  @Transactional(propagation = Propagation.MANDATORY)
  public void acquire() {
    entityManager
        .createNativeQuery("SELECT 1 FROM (SELECT pg_advisory_xact_lock(:key)) AS timetable_lock")
        .setParameter("key", TIMETABLE_LOCK_KEY)
        .getSingleResult();
  }
}

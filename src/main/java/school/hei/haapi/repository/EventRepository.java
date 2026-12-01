package school.hei.haapi.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import school.hei.haapi.endpoint.rest.model.AttendanceStatus;
import school.hei.haapi.model.Event;
import school.hei.haapi.model.StudentAttendance;

@Repository
public interface EventRepository extends JpaRepository<Event, String> {

  @Query("SELECT e FROM Event e WHERE e.beginDatetime BETWEEN :from AND :to")
  List<Event> findEventsBetweenInstant(Instant from, Instant to);

  /** Events that begin inside [from, to). */
  List<Event> findAllByBeginDatetimeGreaterThanEqualAndBeginDatetimeLessThan(
      Instant from, Instant to);

  /** Events whose time span crosses [from, to). */
  @Query("SELECT e FROM Event e WHERE e.beginDatetime < :to AND e.endDatetime > :from")
  List<Event> findAllOverlapping(Instant from, Instant to);

  /** Includes soft deleted events, which the timetable history may restore. */
  @Query(nativeQuery = true, value = "SELECT * FROM \"event\" WHERE id IN (:ids)")
  List<Event> findAllByIdIncludingDeleted(Collection<String> ids);

  /** Soft deletes the event only if it has not begun yet. Returns the number of deleted rows. */
  @Modifying
  @Query(
      nativeQuery = true,
      value =
          "UPDATE \"event\" SET is_deleted = true WHERE id = :id AND is_deleted = false AND"
              + " begin_datetime > :now")
  int softDeleteIfNotStarted(String id, Instant now);

  @Modifying
  @Query(nativeQuery = true, value = "UPDATE \"event\" SET is_deleted = false WHERE id = :id")
  int restoreDeleted(String id);

  /**
   * @param titlePattern optional title pattern (supports SQL ILIKE syntax, e.g., "%title%")
   */
  @Query(
      value =
          """
    SELECT new school.hei.haapi.model.StudentAttendance(
        participant.event.id,
        participant.event.title,
        participant.event.description,
        participant.event.type,
        participant.status,
        participant.event.beginDatetime,
        participant.event.endDatetime,
        participant.event.room,
        participant.event.place
    )
    FROM EventParticipant participant
    WHERE participant.participant.ref = :studentReference
        AND participant.status = :attendanceStatus
        AND participant.event.beginDatetime >= :fromDatetime
        AND participant.event.endDatetime <= :toDatetime
        AND participant.event.title ILIKE COALESCE(:titlePattern, '%%')
""")
  List<StudentAttendance> findStudentAttendances(
      String studentReference,
      AttendanceStatus attendanceStatus,
      Instant fromDatetime,
      Instant toDatetime,
      String titlePattern);
}

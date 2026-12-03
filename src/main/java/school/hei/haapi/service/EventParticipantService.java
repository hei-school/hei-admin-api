package school.hei.haapi.service;

import static java.time.Instant.now;
import static org.springframework.data.domain.Sort.Direction.ASC;
import static school.hei.haapi.endpoint.rest.model.AttendanceStatus.MISSING;
import static school.hei.haapi.endpoint.rest.model.AttendanceStatus.UNCHECKED;
import static school.hei.haapi.model.User.Status.ENABLED;
import static school.hei.haapi.model.User.Status.SUSPENDED;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import lombok.AllArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import school.hei.haapi.endpoint.rest.model.AttendanceStatus;
import school.hei.haapi.endpoint.rest.model.EventParticipantStats;
import school.hei.haapi.endpoint.rest.model.EventStats;
import school.hei.haapi.model.*;
import school.hei.haapi.model.User.Status;
import school.hei.haapi.model.exception.BadRequestException;
import school.hei.haapi.model.exception.NotFoundException;
import school.hei.haapi.repository.EventParticipantRepository;
import school.hei.haapi.repository.dao.EventParticipantDao;
import school.hei.haapi.service.utils.DateUtils.TimeRange;

@Service
@AllArgsConstructor
public class EventParticipantService {
  private final EventParticipantRepository eventParticipantRepository;
  private final UserService userService;
  private final GroupService groupService;
  private final EventParticipantDao eventParticipantDao;

  public List<EventParticipant> getEventParticipants(
      String eventId,
      PageFromOne page,
      BoundedPageSize pageSize,
      String groupRef,
      String name,
      String ref,
      AttendanceStatus attendanceStatus,
      TimeRange<Instant> eventBeginRange) {

    Pageable pageable =
        PageRequest.of(page.getValue() - 1, pageSize.getValue(), Sort.by(ASC, "participant.ref"));

    return eventParticipantDao.findByCriteria(
        eventId, pageable, groupRef, name, ref, attendanceStatus, eventBeginRange);
  }

  public List<EventParticipant> updateEventParticipants(List<EventParticipant> eventParticipants) {
    return eventParticipantRepository.saveAll(eventParticipants);
  }

  public void createEventParticipantsForAGroup(Group group, Event event) {
    var groupId = group.getId();
    var eventId = event.getId();
    var users = userService.getByGroupId(groupId, Pageable.unpaged());
    var eventParticipants = new ArrayList<EventParticipant>();
    Group actualGroup = groupService.findById(groupId);
    users.forEach(
        user -> {
          Status userStatus = user.getStatus();
          if (!isParticipantAlreadyInEvent(eventId, user.getId())
              && List.of(ENABLED, SUSPENDED).contains(userStatus)) {
            EventParticipant newEventParticipant =
                EventParticipant.builder()
                    .participant(user)
                    .group(actualGroup)
                    .event(event)
                    .status(SUSPENDED.equals(userStatus) ? MISSING : UNCHECKED)
                    .build();
            eventParticipants.add(newEventParticipant);
          }
        });
    eventParticipantRepository.saveAll(eventParticipants);
  }

  /**
   * Adds the members of a group to an event that has no participant yet, without looking them up
   * one by one: a timetable publication creates hundreds of events at once.
   */
  public void createEventParticipantsForANewEvent(Event event, Group group, List<User> members) {
    eventParticipantRepository.saveAll(
        members.stream()
            .filter(member -> List.of(ENABLED, SUSPENDED).contains(member.getStatus()))
            .map(
                member ->
                    EventParticipant.builder()
                        .participant(member)
                        .group(group)
                        .event(event)
                        .status(SUSPENDED.equals(member.getStatus()) ? MISSING : UNCHECKED)
                        .build())
            .toList());
  }

  public void removeEventParticipantsOfGroups(String eventId, Collection<String> groupIds) {
    if (!groupIds.isEmpty()) {
      eventParticipantRepository.deleteAllByEventIdAndGroupIdIn(eventId, groupIds);
    }
  }

  public EventParticipantStats getStudentEventStats(String studentId, Instant from, Instant to) {
    if (from == null && to == null) {
      return generateParticipantStat(studentId);
    }

    Instant fromInstant = from == null ? now() : from;
    Instant toInstant = to == null ? now() : to;

    if (fromInstant.isAfter(toInstant)) {
      throw new BadRequestException("Bad value for filters");
    }

    return generateParticipantStat(studentId, fromInstant, toInstant);
  }

  private EventParticipantStats generateParticipantStat(
      String studentId, Instant from, Instant to) {
    return eventParticipantRepository
        .countEventStatsByStudentIdAndEventBeginBetween(studentId, from, to)
        .toEventParticipantStats();
  }

  private EventParticipantStats generateParticipantStat(String studentId) {
    return eventParticipantRepository
        .countEventStatsByStudentId(studentId)
        .toEventParticipantStats();
  }

  public EventParticipant findById(String id) {
    return eventParticipantRepository
        .findById(id)
        .orElseThrow(
            () -> new NotFoundException("Event participant with id #" + id + "does not exist"));
  }

  public List<EventParticipant> findByEventId(String eventId, Pageable pageable) {
    return eventParticipantRepository
        .findAllByEventId(eventId, pageable)
        .orElseThrow(() -> new NotFoundException("Event with id #" + eventId + " does not exist"));
  }

  public List<EventParticipant> findByEventIdAndGroupRef(
      String eventId, String groupRef, Pageable pageable) {
    return eventParticipantRepository
        .findAllByEventIdAndGroupRef(eventId, groupRef, pageable)
        .orElseThrow(() -> new NotFoundException("Event with id #" + eventId + " does not exist"));
  }

  public EventStats getEventStats(String eventId) {
    return eventParticipantRepository.countEventStatsByEventId(eventId).toEventStats();
  }

  public EventStats getOverallEventStats() {
    return eventParticipantRepository.countOverallEventStats().toEventStats();
  }

  public EventStats getEventStats(Instant from, Instant to) {
    return eventParticipantRepository.countEventStatsByEventBeginBetween(from, to).toEventStats();
  }

  private boolean isParticipantAlreadyInEvent(String eventId, String userId) {
    return eventParticipantRepository.existsByEventIdAndParticipantId(eventId, userId);
  }
}

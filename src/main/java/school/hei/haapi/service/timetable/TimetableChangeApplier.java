package school.hei.haapi.service.timetable;

import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;
import static school.hei.haapi.endpoint.rest.model.TimetableSkipReason.STARTED;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.AllArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import school.hei.haapi.model.Course;
import school.hei.haapi.model.Event;
import school.hei.haapi.model.Group;
import school.hei.haapi.model.User;
import school.hei.haapi.model.timetable.EventSnapshot;
import school.hei.haapi.model.timetable.PlannedChange;
import school.hei.haapi.repository.CourseRepository;
import school.hei.haapi.repository.EventRepository;
import school.hei.haapi.repository.GroupRepository;
import school.hei.haapi.repository.UserRepository;
import school.hei.haapi.service.EventParticipantService;
import school.hei.haapi.service.UserService;

/**
 * Writes planned changes into the calendar. Must run inside the transaction that holds the
 * timetable lock. A change on an event that started in the meantime is skipped, not written.
 */
@Component
@AllArgsConstructor
public class TimetableChangeApplier {
  private final EventRepository eventRepository;
  private final GroupRepository groupRepository;
  private final CourseRepository courseRepository;
  private final UserRepository userRepository;
  private final UserService userService;
  private final EventParticipantService eventParticipantService;

  /** Returns the changes as written: created events get their id, raced ones are skipped. */
  public List<PlannedChange> apply(List<PlannedChange> changes, Instant now) {
    var references = loadReferences(changes);
    var written = new ArrayList<PlannedChange>();
    for (PlannedChange change : changes) {
      written.add(change.isApplied() ? apply(change, references, now) : change);
    }
    return written;
  }

  private PlannedChange apply(PlannedChange change, References references, Instant now) {
    return switch (change.operation()) {
      case CREATE -> create(change, references);
      case UPDATE ->
          eventRepository
              .findById(change.eventId())
              .filter(event -> event.getBeginDatetime().isAfter(now))
              .map(event -> update(event, change, references))
              .orElseGet(() -> change.skipped(STARTED));
      case DELETE ->
          eventRepository.softDeleteIfNotStarted(change.eventId(), now) == 1
              ? change
              : change.skipped(STARTED);
      case RESURRECT -> {
        var event =
            eventRepository.findAllByIdIncludingDeleted(List.of(change.eventId())).getFirst();
        event.setDeleted(false);
        yield update(event, change, references);
      }
    };
  }

  private PlannedChange create(PlannedChange change, References references) {
    var event = eventRepository.save(fill(new Event(), change.after(), references));
    event
        .getGroups()
        .forEach(
            group ->
                eventParticipantService.createEventParticipantsForANewEvent(
                    event, group, membersOf(group.getId(), references)));
    return change.withEventId(event.getId());
  }

  private PlannedChange update(Event event, PlannedChange change, References references) {
    Set<String> previousGroupIds = event.getGroups().stream().map(Group::getId).collect(toSet());
    var saved = eventRepository.save(fill(event, change.after(), references));
    var removedGroupIds =
        previousGroupIds.stream().filter(id -> !change.after().groupIds().contains(id)).toList();
    eventParticipantService.removeEventParticipantsOfGroups(saved.getId(), removedGroupIds);
    saved.getGroups().stream()
        .filter(group -> !previousGroupIds.contains(group.getId()))
        .forEach(group -> eventParticipantService.createEventParticipantsForAGroup(group, saved));
    return change;
  }

  private List<User> membersOf(String groupId, References references) {
    return references
        .membersByGroupId()
        .computeIfAbsent(groupId, id -> userService.getByGroupId(id, Pageable.unpaged()));
  }

  private static Event fill(Event event, EventSnapshot state, References references) {
    event.setType(state.type());
    event.setTitle(state.title());
    event.setRoom(state.room());
    event.setPlace(state.place());
    event.setBeginDatetime(state.beginDatetime());
    event.setEndDatetime(state.endDatetime());
    event.setOnline(state.online());
    event.setCourse(state.courseId() == null ? null : references.courses().get(state.courseId()));
    event.setPlanner(
        state.plannerId() == null ? null : references.planners().get(state.plannerId()));
    event.setGroups(
        new ArrayList<>(
            state.groups().stream().map(group -> references.groups().get(group.id())).toList()));
    return event;
  }

  private References loadReferences(List<PlannedChange> changes) {
    var states = changes.stream().map(PlannedChange::after).filter(Objects::nonNull).toList();
    return new References(
        byId(
            groupRepository.findAllById(
                states.stream().flatMap(state -> state.groupIds().stream()).distinct().toList()),
            Group::getId),
        byId(
            courseRepository.findAllById(ids(states.stream().map(EventSnapshot::courseId))),
            Course::getId),
        byId(
            userRepository.findAllById(ids(states.stream().map(EventSnapshot::plannerId))),
            User::getId),
        new HashMap<>());
  }

  private static List<String> ids(Stream<String> ids) {
    return ids.filter(Objects::nonNull).distinct().toList();
  }

  private static <T> Map<String, T> byId(List<T> entities, Function<T, String> id) {
    return entities.stream().collect(toMap(id, Function.identity()));
  }

  private record References(
      Map<String, Group> groups,
      Map<String, Course> courses,
      Map<String, User> planners,
      Map<String, List<User>> membersByGroupId) {}
}

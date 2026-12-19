package school.hei.haapi.model.timetable;

import static java.util.Comparator.comparing;
import static school.hei.haapi.model.Event.RoomName.ALGEBRE;
import static school.hei.haapi.model.Event.RoomName.UNKNOWN;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import school.hei.haapi.endpoint.rest.model.EventType;
import school.hei.haapi.model.Course;
import school.hei.haapi.model.Event;
import school.hei.haapi.model.Event.PlaceName;
import school.hei.haapi.model.Event.RoomName;
import school.hei.haapi.model.Group;
import school.hei.haapi.model.User;

/**
 * Immutable state of an event as the timetable sees it: what an import writes, what a version
 * stores before and after a change, and what a rollback restores. The description and the color of
 * an event are not part of it, so the timetable never touches them.
 */
public record EventSnapshot(
    String eventId,
    List<SnapshotGroup> groups,
    Instant beginDatetime,
    Instant endDatetime,
    EventType type,
    RoomName room,
    PlaceName place,
    String courseId,
    String courseCode,
    String plannerId,
    String plannerRef,
    boolean online,
    String title) {

  /** Rooms where several groups can be at the same time. */
  private static final Set<RoomName> SHARED_ROOMS = Set.of(ALGEBRE, UNKNOWN);

  public EventSnapshot {
    groups = groups.stream().sorted(comparing(SnapshotGroup::id)).toList();
  }

  public record SnapshotGroup(String id, String ref) {
    public static SnapshotGroup of(Group group) {
      return new SnapshotGroup(group.getId(), group.getRef());
    }
  }

  public static EventSnapshot of(Event event) {
    Course course = event.getCourse();
    User planner = event.getPlanner();
    List<Group> eventGroups = event.getGroups() == null ? List.of() : event.getGroups();
    return new EventSnapshot(
        event.getId(),
        eventGroups.stream().map(SnapshotGroup::of).toList(),
        event.getBeginDatetime(),
        event.getEndDatetime(),
        event.getType(),
        event.getRoom(),
        event.getPlace(),
        course == null ? null : course.getId(),
        course == null ? null : course.getCode(),
        planner == null ? null : planner.getId(),
        planner == null ? null : planner.getRef(),
        event.isOnline(),
        event.getTitle());
  }

  public EventSnapshot withEventId(String newEventId) {
    return new EventSnapshot(
        newEventId,
        groups,
        beginDatetime,
        endDatetime,
        type,
        room,
        place,
        courseId,
        courseCode,
        plannerId,
        plannerRef,
        online,
        title);
  }

  public EventSnapshot withGroups(List<SnapshotGroup> newGroups) {
    return new EventSnapshot(
        eventId,
        newGroups,
        beginDatetime,
        endDatetime,
        type,
        room,
        place,
        courseId,
        courseCode,
        plannerId,
        plannerRef,
        online,
        title);
  }

  public Set<String> groupIds() {
    return groups.stream().map(SnapshotGroup::id).collect(Collectors.toSet());
  }

  public String groupRefs() {
    return groups.stream().map(SnapshotGroup::ref).collect(Collectors.joining(", "));
  }

  public boolean isStartedAt(Instant now) {
    return !beginDatetime.isAfter(now);
  }

  @JsonIgnore
  public boolean isInSharedRoom() {
    return room == null || SHARED_ROOMS.contains(room);
  }

  public boolean overlaps(EventSnapshot other) {
    return beginDatetime.isBefore(other.endDatetime) && other.beginDatetime.isBefore(endDatetime);
  }

  /** Same timetable content, whatever the event id and the denormalized refs and codes. */
  public boolean hasSameContentAs(EventSnapshot other) {
    return groupIds().equals(other.groupIds())
        && beginDatetime.equals(other.beginDatetime)
        && endDatetime.equals(other.endDatetime)
        && type == other.type
        && room == other.room
        && place == other.place
        && Objects.equals(courseId, other.courseId)
        && Objects.equals(plannerId, other.plannerId)
        && online == other.online
        && Objects.equals(title, other.title);
  }

  /** Stable text of the content, used to fingerprint a set of changes. */
  public String canonicalContent() {
    return String.join(
        "|",
        groups.stream().map(SnapshotGroup::id).collect(Collectors.joining(",")),
        String.valueOf(beginDatetime),
        String.valueOf(endDatetime),
        String.valueOf(type),
        String.valueOf(room),
        String.valueOf(place),
        String.valueOf(courseId),
        String.valueOf(plannerId),
        String.valueOf(online),
        String.valueOf(title));
  }
}

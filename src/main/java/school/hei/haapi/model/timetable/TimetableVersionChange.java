package school.hei.haapi.model.timetable;

import static jakarta.persistence.EnumType.STRING;
import static jakarta.persistence.GenerationType.IDENTITY;
import static org.hibernate.type.SqlTypes.JSON;
import static org.hibernate.type.SqlTypes.NAMED_ENUM;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import school.hei.haapi.endpoint.rest.model.TimetableChangeOperation;
import school.hei.haapi.endpoint.rest.model.TimetableSkipReason;

@Entity
@Table(name = "\"timetable_version_change\"")
@Getter
@Setter
@ToString
@Builder(toBuilder = true)
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode
public class TimetableVersionChange {
  @Id
  @GeneratedValue(strategy = IDENTITY)
  private String id;

  @ManyToOne
  @JoinColumn(name = "version_id", nullable = false, updatable = false)
  @ToString.Exclude
  @EqualsAndHashCode.Exclude
  private TimetableVersion version;

  private int position;

  /** Plain id rather than a relation: the event may be soft deleted. */
  private String eventId;

  @JdbcTypeCode(NAMED_ENUM)
  @Enumerated(STRING)
  @Column(nullable = false)
  private TimetableChangeOperation operation;

  @JdbcTypeCode(JSON)
  private EventSnapshot before;

  @JdbcTypeCode(JSON)
  private EventSnapshot after;

  private boolean applied;

  @JdbcTypeCode(NAMED_ENUM)
  @Enumerated(STRING)
  private TimetableSkipReason skipReason;

  public static TimetableVersionChange of(
      TimetableVersion version, int position, PlannedChange change) {
    return TimetableVersionChange.builder()
        .version(version)
        .position(position)
        .eventId(change.eventId())
        .operation(change.operation())
        .before(change.before())
        .after(change.after())
        .applied(change.isApplied())
        .skipReason(change.skipReason())
        .build();
  }

  public PlannedChange toPlannedChange() {
    return new PlannedChange(operation, eventId, before, after, skipReason);
  }
}

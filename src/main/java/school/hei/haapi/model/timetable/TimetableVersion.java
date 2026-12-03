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
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import school.hei.haapi.endpoint.rest.model.TimetableVersionStatus;
import school.hei.haapi.endpoint.rest.model.TimetableVersionType;
import school.hei.haapi.model.User;

@Entity
@Table(name = "\"timetable_version\"")
@Getter
@Setter
@ToString
@Builder(toBuilder = true)
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode
public class TimetableVersion {
  @Id
  @GeneratedValue(strategy = IDENTITY)
  private String id;

  /** Set once the version is published: versions are numbered in publication order. */
  private Integer number;

  @JdbcTypeCode(NAMED_ENUM)
  @Enumerated(STRING)
  @Column(nullable = false)
  private TimetableVersionType type;

  @JdbcTypeCode(NAMED_ENUM)
  @Enumerated(STRING)
  @Column(nullable = false)
  private TimetableVersionStatus status;

  @ManyToOne
  @JoinColumn(name = "import_id", updatable = false)
  @ToString.Exclude
  @EqualsAndHashCode.Exclude
  private TimetableImport timetableImport;

  private Integer rollbackTarget;

  private LocalDate periodStart;

  private LocalDate periodEnd;

  private String diffHash;

  private Instant previewedAt;

  @Builder.Default
  @JdbcTypeCode(JSON)
  @ToString.Exclude
  @EqualsAndHashCode.Exclude
  private List<TimetableIssue> issues = List.of();

  @ManyToOne
  @JoinColumn(name = "author_id", updatable = false)
  @ToString.Exclude
  @EqualsAndHashCode.Exclude
  private User author;

  @EqualsAndHashCode.Exclude @CreationTimestamp private Instant createdAt;

  private Instant publishedAt;
}

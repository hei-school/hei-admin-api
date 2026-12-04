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
import school.hei.haapi.endpoint.rest.model.TimetableImportStatus;
import school.hei.haapi.model.User;

@Entity
@Table(name = "\"timetable_import\"")
@Getter
@Setter
@ToString
@Builder(toBuilder = true)
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode
public class TimetableImport {
  @Id
  @GeneratedValue(strategy = IDENTITY)
  private String id;

  @JdbcTypeCode(NAMED_ENUM)
  @Enumerated(STRING)
  @Column(nullable = false)
  private TimetableImportStatus status;

  private String fileName;

  private String fileKey;

  private boolean allPromotions;

  @Builder.Default
  @JdbcTypeCode(JSON)
  @ToString.Exclude
  private List<String> promotionIds = List.of();

  private LocalDate periodStart;

  /** Last day of the period, included. */
  private LocalDate periodEnd;

  /** The target state described by the file: one snapshot per line, without event id. */
  @Builder.Default
  @JdbcTypeCode(JSON)
  @ToString.Exclude
  @EqualsAndHashCode.Exclude
  private List<EventSnapshot> slots = List.of();

  @Builder.Default
  @JdbcTypeCode(JSON)
  @ToString.Exclude
  @EqualsAndHashCode.Exclude
  private List<PlannedChange> changes = List.of();

  @Builder.Default
  @JdbcTypeCode(JSON)
  @ToString.Exclude
  @EqualsAndHashCode.Exclude
  private List<TimetableIssue> issues = List.of();

  private String diffHash;

  private Instant previewedAt;

  @ManyToOne
  @JoinColumn(name = "created_by", updatable = false)
  @ToString.Exclude
  @EqualsAndHashCode.Exclude
  private User createdBy;

  @EqualsAndHashCode.Exclude @CreationTimestamp private Instant createdAt;
}

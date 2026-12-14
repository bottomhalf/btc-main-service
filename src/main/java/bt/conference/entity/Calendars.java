package bt.conference.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "calendars", schema = "public")
public class Calendars {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "\"calendarId\"")
    private Long calendarId;

    @Column(name = "\"organizationId\"", nullable = false)
    private Long organizationId;

    @Column(name = "\"ownerUserId\"")
    private Long ownerUserId;

    @Column(name = "\"calendarName\"", nullable = false, length = 150)
    private String calendarName;

    @Column(name = "\"calendarType\"", nullable = false, length = 30)
    private String calendarType;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "\"colorHex\"", nullable = false, length = 15)
    private String colorHex;

    @Column(name = "timezone", nullable = false, length = 100)
    private String timezone;

    @Column(name = "\"isDefault\"", nullable = false)
    private Boolean isDefault;

    @Column(name = "\"isPublic\"", nullable = false)
    private Boolean isPublic;

    @Column(name = "\"isActive\"", nullable = false)
    private Boolean isActive;

    @Column(name = "\"createdAt\"", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "\"updatedAt\"", nullable = false)
    private OffsetDateTime updatedAt;

    @Column(name = "\"deletedAt\"")
    private OffsetDateTime deletedAt;
}

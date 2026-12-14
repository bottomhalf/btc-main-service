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
@Table(name = "organizations", schema = "public")
public class Organization {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "\"organizationId\"")
    private Long organizationId;

    @Column(name = "\"organizationName\"", nullable = false, length = 250)
    private String organizationName;

    @Column(name = "\"organizationCode\"", nullable = false, unique = true, length = 50)
    private String organizationCode;

    @Column(name = "\"organizationType\"", length = 50)
    private String organizationType;

    @Column(name = "industry", length = 100)
    private String industry;

    @Column(name = "website", length = 250)
    private String website;

    @Column(name = "\"logoUrl\"", columnDefinition = "text")
    private String logoUrl;

    @Column(name = "email", length = 250)
    private String email;

    @Column(name = "\"phoneNumber\"", length = 30)
    private String phoneNumber;

    @Column(name = "\"countryCode\"", length = 5)
    private String countryCode;

    @Column(name = "timezone", nullable = false, length = 100)
    private String timezone;

    @Column(name = "\"defaultLanguage\"", nullable = false, length = 20)
    private String defaultLanguage;

    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "\"createdAt\"", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "\"updatedAt\"", nullable = false)
    private OffsetDateTime updatedAt;

    @Column(name = "\"createdBy\"")
    private Long createdBy;

    @Column(name = "\"updatedBy\"")
    private Long updatedBy;

    @Column(name = "\"deletedAt\"")
    private OffsetDateTime deletedAt;
}

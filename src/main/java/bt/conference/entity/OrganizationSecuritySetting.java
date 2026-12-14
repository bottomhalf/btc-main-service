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
@Table(name = "organization_security_settings", schema = "public")
public class OrganizationSecuritySetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "\"securitySettingId\"")
    private Long securitySettingId;

    @Column(name = "\"organizationId\"", nullable = false, unique = true)
    private Long organizationId;

    @Column(name = "\"enforceMfa\"", nullable = false)
    private Boolean enforceMfa;

    @Column(name = "\"enforceSso\"", nullable = false)
    private Boolean enforceSso;

    @Column(name = "\"sessionTimeoutMinutes\"", nullable = false)
    private Integer sessionTimeoutMinutes;

    @Column(name = "\"passwordExpiryDays\"")
    private Integer passwordExpiryDays;

    @Column(name = "\"allowPersonalEmail\"", nullable = false)
    private Boolean allowPersonalEmail;

    @Column(name = "\"ipRestrictionEnabled\"", nullable = false)
    private Boolean ipRestrictionEnabled;

    @Column(name = "\"createdAt\"", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "\"updatedAt\"", nullable = false)
    private OffsetDateTime updatedAt;
}

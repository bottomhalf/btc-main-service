package bt.conference.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "organization_roles", schema = "public")
public class OrganizationRole {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "\"roleId\"")
    private Long roleId;

    @Column(name = "\"organizationId\"", nullable = false)
    private Long organizationId;

    @Column(name = "\"roleName\"", nullable = false, length = 100)
    private String roleName;

    @Column(name = "\"roleCode\"", nullable = false, length = 50)
    private String roleCode;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "\"isSystemRole\"", nullable = false)
    private Boolean isSystemRole;

    @Column(name = "\"isActive\"", nullable = false)
    private Boolean isActive;
}

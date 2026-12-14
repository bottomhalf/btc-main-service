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
@IdClass(OrganizationUserRoleId.class)
@Table(name = "organization_user_roles", schema = "public")
public class OrganizationUserRole {

    @Id
    @Column(name = "\"userId\"")
    private Long userId;

    @Id
    @Column(name = "\"roleId\"")
    private Long roleId;

    @Column(name = "\"assignedAt\"", nullable = false)
    private OffsetDateTime assignedAt;

    @Column(name = "\"assignedBy\"")
    private Long assignedBy;
}

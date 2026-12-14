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
@Table(name = "organization_departments", schema = "public")
public class OrganizationDepartment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "\"departmentId\"")
    private Long departmentId;

    @Column(name = "\"organizationId\"", nullable = false)
    private Long organizationId;

    @Column(name = "\"departmentName\"", nullable = false, length = 150)
    private String departmentName;

    @Column(name = "\"departmentCode\"", length = 50)
    private String departmentCode;

    @Column(name = "\"parentDepartmentId\"")
    private Long parentDepartmentId;

    @Column(name = "\"headUserId\"")
    private Long headUserId;

    @Column(name = "\"isActive\"", nullable = false)
    private Boolean isActive;

    @Column(name = "\"createdAt\"", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "\"updatedAt\"", nullable = false)
    private OffsetDateTime updatedAt;
}

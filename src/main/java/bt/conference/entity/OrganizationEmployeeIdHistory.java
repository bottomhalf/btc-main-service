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
@Table(name = "organization_employee_id_history", schema = "public")
public class OrganizationEmployeeIdHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "\"historyId\"")
    private Long historyId;

    @Column(name = "\"organizationId\"", nullable = false)
    private Long organizationId;

    @Column(name = "\"userId\"")
    private Long userId;

    @Column(name = "\"employeeCode\"", nullable = false, length = 50)
    private String employeeCode;

    @Column(name = "\"assignedAt\"", nullable = false)
    private OffsetDateTime assignedAt;

    @Column(name = "\"releasedAt\"")
    private OffsetDateTime releasedAt;

    @Column(name = "status", nullable = false, length = 20)
    private String status;
}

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
@Table(name = "organization_employee_id_policies", schema = "public")
public class OrganizationEmployeeIdPolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "\"policyId\"")
    private Long policyId;

    @Column(name = "\"organizationId\"", nullable = false, unique = true)
    private Long organizationId;

    @Column(name = "\"generationType\"", nullable = false, length = 30)
    private String generationType;

    @Column(name = "prefix", nullable = false, length = 20)
    private String prefix;

    @Column(name = "\"prefixLength\"", nullable = false)
    private Integer prefixLength;

    @Column(name = "\"numericLength\"", nullable = false)
    private Integer numericLength;

    @Column(name = "\"totalLength\"", nullable = false)
    private Integer totalLength;

    @Column(name = "\"startNumber\"", nullable = false)
    private Long startNumber;

    @Column(name = "\"nextNumber\"", nullable = false)
    private Long nextNumber;

    @Column(name = "separator", nullable = false, length = 5)
    private String separator;

    @Column(name = "\"allowManualAssignment\"", nullable = false)
    private Boolean allowManualAssignment;

    @Column(name = "\"isActive\"", nullable = false)
    private Boolean isActive;

    @Column(name = "\"createdAt\"", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "\"updatedAt\"", nullable = false)
    private OffsetDateTime updatedAt;
}

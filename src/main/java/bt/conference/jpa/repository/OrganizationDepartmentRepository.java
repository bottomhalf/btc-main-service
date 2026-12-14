package bt.conference.jpa.repository;

import bt.conference.entity.OrganizationDepartment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OrganizationDepartmentRepository extends JpaRepository<OrganizationDepartment, Long> {
    Optional<OrganizationDepartment> findFirstByOrganizationIdAndDepartmentNameIgnoreCase(Long organizationId, String departmentName);
}

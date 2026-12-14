package bt.conference.jpa.repository;

import bt.conference.entity.OrganizationRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OrganizationRoleRepository extends JpaRepository<OrganizationRole, Long> {
    Optional<OrganizationRole> findByOrganizationIdAndRoleCode(Long organizationId, String roleCode);
}

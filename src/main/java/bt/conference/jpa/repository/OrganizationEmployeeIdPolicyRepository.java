package bt.conference.jpa.repository;

import bt.conference.entity.OrganizationEmployeeIdPolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OrganizationEmployeeIdPolicyRepository extends JpaRepository<OrganizationEmployeeIdPolicy, Long> {
    Optional<OrganizationEmployeeIdPolicy> findByOrganizationId(Long organizationId);
}

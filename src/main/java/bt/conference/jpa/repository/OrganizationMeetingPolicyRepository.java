package bt.conference.jpa.repository;

import bt.conference.entity.OrganizationMeetingPolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OrganizationMeetingPolicyRepository extends JpaRepository<OrganizationMeetingPolicy, Long> {
    Optional<OrganizationMeetingPolicy> findByOrganizationId(Long organizationId);
}

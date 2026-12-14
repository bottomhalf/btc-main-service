package bt.conference.jpa.repository;

import bt.conference.entity.OrganizationSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OrganizationSubscriptionRepository extends JpaRepository<OrganizationSubscription, Long> {

    @Query("""
            SELECT s FROM OrganizationSubscription s
            WHERE s.organizationId = :organizationId
              AND s.status IN ('TRIAL', 'ACTIVE')
            """)
    Optional<OrganizationSubscription> findCurrentByOrganizationId(@Param("organizationId") Long organizationId);
}

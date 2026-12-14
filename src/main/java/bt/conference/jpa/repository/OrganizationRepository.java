package bt.conference.jpa.repository;

import bt.conference.entity.Organization;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OrganizationRepository extends JpaRepository<Organization, Long> {

    Optional<Organization> findByOrganizationIdAndDeletedAtIsNull(Long organizationId);

    Optional<Organization> findByOrganizationCodeIgnoreCaseAndDeletedAtIsNull(String organizationCode);

    boolean existsByOrganizationCodeIgnoreCase(String organizationCode);

    boolean existsByOrganizationCodeIgnoreCaseAndOrganizationIdNot(String organizationCode, Long organizationId);

    @Query("""
            SELECT o FROM Organization o
            WHERE o.deletedAt IS NULL
              AND (:status IS NULL OR UPPER(o.status) = UPPER(:status))
              AND (:term IS NULL OR LOWER(o.organizationName) LIKE LOWER(CONCAT('%', :term, '%'))
                   OR LOWER(o.organizationCode) LIKE LOWER(CONCAT('%', :term, '%'))
                   OR LOWER(COALESCE(o.organizationType, '')) LIKE LOWER(CONCAT('%', :term, '%')))
            """)
    Page<Organization> searchActiveOrganizations(
            @Param("status") String status,
            @Param("term") String term,
            Pageable pageable
    );
}

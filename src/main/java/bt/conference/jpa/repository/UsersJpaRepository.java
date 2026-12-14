package bt.conference.jpa.repository;

import bt.conference.entity.Users;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface UsersJpaRepository extends JpaRepository<Users, Long> {
    boolean existsByEmailIgnoreCase(String email);

    boolean existsByMobile(String mobile);

    boolean existsByOrganizationIdAndEmployeeCodeIgnoreCase(Long organizationId, String employeeCode);

    boolean existsByOrganizationIdAndEmployeeCodeIgnoreCaseAndUserIdNot(Long organizationId, String employeeCode, Long userId);

    Optional<Users> findFirstByOrganizationIdAndIsOrganizationAdminTrue(Long organizationId);

    @Query("""
            SELECT u FROM Users u
            WHERE (u.employeeCode IS NOT NULL AND UPPER(u.employeeCode) IN :employeeCodes)
               OR (u.email IS NOT NULL AND LOWER(u.email) IN :emails)
               OR u.userId IN :userIds
            """)
    List<Users> findAllMatchingForEnrichment(
            @Param("employeeCodes") Collection<String> employeeCodes,
            @Param("emails") Collection<String> emails,
            @Param("userIds") Collection<Long> userIds
    );
}

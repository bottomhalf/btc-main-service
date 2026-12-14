package bt.conference.jpa.repository;

import bt.conference.entity.Users;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UsersJpaRepository extends JpaRepository<Users, Long> {
    boolean existsByEmailIgnoreCase(String email);

    boolean existsByMobile(String mobile);

    Optional<Users> findFirstByOrganizationIdAndIsOrganizationAdminTrue(Long organizationId);
}

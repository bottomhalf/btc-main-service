package bt.conference.jpa.repository;

import bt.conference.entity.Login;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface LoginRepository extends JpaRepository<Login, Long> {
    boolean existsByEmailIgnoreCase(String email);

    boolean existsByMobile(String mobile);

    Optional<Login> findFirstByUserId(Long userId);
}

package bt.conference.jpa.repository;

import bt.conference.entity.Calendars;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CalendarsRepository extends JpaRepository<Calendars, Long> {
    boolean existsByOwnerUserIdAndIsDefaultTrue(Long ownerUserId);
}

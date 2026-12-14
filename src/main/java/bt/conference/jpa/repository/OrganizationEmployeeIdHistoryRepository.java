package bt.conference.jpa.repository;

import bt.conference.entity.OrganizationEmployeeIdHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface OrganizationEmployeeIdHistoryRepository extends JpaRepository<OrganizationEmployeeIdHistory, Long> {
}

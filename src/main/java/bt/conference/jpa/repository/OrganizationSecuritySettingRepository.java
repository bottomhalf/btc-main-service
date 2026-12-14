package bt.conference.jpa.repository;

import bt.conference.entity.OrganizationSecuritySetting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OrganizationSecuritySettingRepository extends JpaRepository<OrganizationSecuritySetting, Long> {
    Optional<OrganizationSecuritySetting> findByOrganizationId(Long organizationId);
}

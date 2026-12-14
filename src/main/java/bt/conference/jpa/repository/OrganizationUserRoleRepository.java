package bt.conference.jpa.repository;

import bt.conference.entity.OrganizationUserRole;
import bt.conference.entity.OrganizationUserRoleId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface OrganizationUserRoleRepository extends JpaRepository<OrganizationUserRole, OrganizationUserRoleId> {
}

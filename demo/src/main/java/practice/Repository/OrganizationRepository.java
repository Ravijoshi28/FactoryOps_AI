package practice.Repository;

import org.springframework.data.jpa.repository.JpaRepository;
import practice.entity.Organization;

public interface OrganizationRepository extends JpaRepository<Organization, Long> { }

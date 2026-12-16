
package practice.Repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import practice.entity.User;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;


public interface UserRepository extends JpaRepository<User,Long>{

boolean existsByEmailIgnoreCase(String email);

Optional<User> findByEmailIgnoreCase(String email);

List<User> findAllByOrganizationIdOrderByNameAsc(Long organizationId);

Page<User> findAllByOrganizationIdOrderByNameAsc(Long organizationId, Pageable pageable);

Optional<User> findByIdAndOrganizationId(Long id, Long organizationId);
}

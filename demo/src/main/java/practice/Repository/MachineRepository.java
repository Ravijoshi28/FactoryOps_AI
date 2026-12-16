package practice.Repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import practice.entity.Machine;

import java.util.Optional;

public interface MachineRepository extends JpaRepository<Machine, Long> {
    Page<Machine> findAllByOrganizationId(Long organizationId, Pageable pageable);
    Optional<Machine> findByIdAndOrganizationId(Long id, Long organizationId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Machine m where m.id = :machineId and m.organization.id = :organizationId")
    Optional<Machine> findByIdAndOrganizationIdForUpdate(@Param("machineId") Long machineId,
                                                         @Param("organizationId") Long organizationId);
    boolean existsByOrganizationIdAndMachineCode(Long organizationId, String machineCode);
}

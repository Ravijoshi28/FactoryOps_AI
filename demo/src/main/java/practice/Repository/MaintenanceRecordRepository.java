package practice.Repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import practice.entity.MaintenanceRecord;

public interface MaintenanceRecordRepository extends JpaRepository<MaintenanceRecord, Long> {
    @Query("select r from MaintenanceRecord r where r.machine.id = :machineId " +
            "and r.machine.organization.id = :organizationId")
    Page<MaintenanceRecord> findMachineHistory(@Param("machineId") Long machineId,
                                              @Param("organizationId") Long organizationId,
                                              Pageable pageable);

    @Query("select r from MaintenanceRecord r where r.machine.id = :machineId " +
            "and r.machine.organization.id = :organizationId and r.performedAt <= :before")
    Page<MaintenanceRecord> findMachineHistoryBefore(@Param("machineId") Long machineId,
            @Param("organizationId") Long organizationId, @Param("before") Instant before, Pageable pageable);
}

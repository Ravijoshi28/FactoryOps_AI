package practice.Repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.Optional;
import practice.entity.SensorReading;

public interface SensorReadingRepository extends JpaRepository<SensorReading, Long> {
    Page<SensorReading> findAllByMachineIdOrderByRecordedAtDesc(Long machineId, Pageable pageable);
    Optional<SensorReading> findFirstByMachineIdAndRecordedAtLessThanEqualOrderByRecordedAtDesc(Long machineId, Instant detectedAt);
    boolean existsByMachineIdAndRecordedAt(Long machineId, Instant recordedAt);
}

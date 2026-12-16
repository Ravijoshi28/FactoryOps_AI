package practice.Repository;

import java.util.Collection;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import practice.entity.Incident;
import practice.entity.IncidentSeverity;
import practice.entity.IncidentStatus;
import jakarta.persistence.LockModeType;

public interface IncidentRepository extends JpaRepository<Incident, Long> {
    Page<Incident> findAllByMachineIdOrderByDetectedAtDesc(Long machineId, Pageable pageable);
    Optional<Incident> findFirstByMachineIdAndStatusInOrderByDetectedAtDesc(Long machineId,
                                                                            Collection<IncidentStatus> activeStatuses);

    @Query("select i from Incident i join i.machine m where m.organization.id = :organizationId " +
            "and (:machineId is null or m.id = :machineId) " +
            "and (:status is null or i.status = :status) " +
            "and (:severity is null or i.severity = :severity)")
    Page<Incident> searchForOrganization(@Param("organizationId") Long organizationId,
                                         @Param("machineId") Long machineId,
                                         @Param("status") IncidentStatus status,
                                         @Param("severity") IncidentSeverity severity,
                                         Pageable pageable);

    @Query("select i from Incident i join i.machine m where i.id = :incidentId and m.organization.id = :organizationId")
    Optional<Incident> findByIdAndOrganizationId(@Param("incidentId") Long incidentId,
                                                  @Param("organizationId") Long organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Incident i join i.machine m where i.id = :incidentId and m.organization.id = :organizationId")
    Optional<Incident> findByIdAndOrganizationIdForUpdate(@Param("incidentId") Long incidentId,
                                                           @Param("organizationId") Long organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Incident i where i.id = :incidentId")
    Optional<Incident> findByIdForDiagnosisUpdate(@Param("incidentId") Long incidentId);

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query(value = "update incidents set diagnosis_status = 'FAILED', diagnosis_updated_at = CURRENT_TIMESTAMP " +
            "where diagnosis_status in ('PENDING', 'PROCESSING') and diagnosis_updated_at < :cutoff", nativeQuery = true)
    int markStaleDiagnosesFailed(@Param("cutoff") java.time.Instant cutoff);
}

package practice.Repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import practice.entity.IncidentDiagnosis;

public interface IncidentDiagnosisRepository extends JpaRepository<IncidentDiagnosis, Long> {
    Optional<IncidentDiagnosis> findByIncidentIdAndIdempotencyKey(Long incidentId, String idempotencyKey);
    Optional<IncidentDiagnosis> findTopByIncidentIdOrderByVersionDesc(Long incidentId);

    @Query("select coalesce(max(d.version), 0) from IncidentDiagnosis d where d.incident.id = :incidentId")
    int findMaxVersion(@Param("incidentId") Long incidentId);
}

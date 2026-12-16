package practice.Repository;

import java.util.Optional;
import java.util.Collection;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import practice.entity.WorkOrder;
import practice.entity.WorkOrderStatus;

public interface WorkOrderRepository extends JpaRepository<WorkOrder, Long> {
    @Query("select w from WorkOrder w where w.machine.organization.id = :organizationId " +
            "and (:incidentId is null or w.incident.id = :incidentId) " +
            "and (:machineId is null or w.machine.id = :machineId)")
    Page<WorkOrder> searchForOrganization(@Param("organizationId") Long organizationId,
                                          @Param("incidentId") Long incidentId,
                                          @Param("machineId") Long machineId,
                                          Pageable pageable);

    @Query("select w from WorkOrder w where w.id = :workOrderId and w.machine.organization.id = :organizationId")
    Optional<WorkOrder> findByIdAndOrganizationId(@Param("workOrderId") Long workOrderId,
                                                   @Param("organizationId") Long organizationId);

    boolean existsByIncidentIdAndStatusIn(Long incidentId, Collection<WorkOrderStatus> statuses);

    boolean existsByAssignedTechnicianIdAndStatusIn(Long technicianId, Collection<WorkOrderStatus> statuses);
}

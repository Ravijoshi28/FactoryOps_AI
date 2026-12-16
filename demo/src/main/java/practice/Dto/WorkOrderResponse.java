package practice.Dto;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import practice.entity.WorkOrderPriority;
import practice.entity.WorkOrderStatus;

public record WorkOrderResponse(Long id, Long incidentId, Long machineId, String machineName,
                                String machineCode, Long assignedTechnicianId, String assignedTechnicianName,
                                String description, WorkOrderPriority priority, WorkOrderStatus status,
                                Instant scheduledAt, Instant completedAt, String cancellationReason,
                                List<WorkOrderPartResponse> requiredParts,
                                LocalDateTime createdAt, LocalDateTime updatedAt) { }

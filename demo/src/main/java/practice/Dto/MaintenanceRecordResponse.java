package practice.Dto;

import java.time.Instant;
import practice.entity.MaintenanceType;

public record MaintenanceRecordResponse(Long id, Long machineId, Long incidentId,
                                        String description, MaintenanceType maintenanceType,
                                        Long performedByUserId, String performedByName,
                                        Instant performedAt, String remarks) { }

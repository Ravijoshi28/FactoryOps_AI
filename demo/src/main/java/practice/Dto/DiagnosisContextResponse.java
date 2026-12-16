package practice.Dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record DiagnosisContextResponse(Long incidentId, Long organizationId, Long machineId,
        String title, String description, String symptoms, String severity, Instant detectedAt,
        SensorReadings readings, MachineContext machine, List<MaintenanceContext> maintenanceRecords,
        boolean alreadyProcessed) {
    public record SensorReadings(BigDecimal temperature, BigDecimal vibration,
                                 BigDecimal operatingHours, BigDecimal noiseLevel) { }
    public record MachineContext(Long id, Long organizationId, String name, String code,
            String machineType, String manufacturer, String modelNumber,
            List<MachineOperatingLimitResponse> operatingLimits) { }
    public record MaintenanceContext(Long recordId, Instant performedAt, String maintenanceType,
                                     String description, String outcome) { }
}

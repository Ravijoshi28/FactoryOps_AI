package practice.services;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import practice.Dto.IncidentSummary;
import practice.Dto.SensorIngestionResponse;
import practice.Dto.SensorReadingRequest;
import practice.Dto.SensorReadingResponse;
import practice.Repository.IncidentRepository;
import practice.Repository.MachineRepository;
import practice.Repository.SensorReadingRepository;
import practice.entity.Incident;
import practice.entity.IncidentSeverity;
import practice.entity.IncidentStatus;
import practice.entity.IncidentStatusHistory;
import practice.entity.Machine;
import practice.entity.MachineOperatingLimit;
import practice.entity.MachineStatus;
import practice.entity.SensorReading;
import practice.security.CustomUserDetails;
import practice.integration.IncidentCreatedEvent;
import practice.integration.IncidentEventPublisher;

@Service
public class SensorReadingService {
    private static final int MAX_PAGE_SIZE = 100;
    private static final List<IncidentStatus> ACTIVE_STATUSES = List.of(
            IncidentStatus.OPEN, IncidentStatus.INVESTIGATING, IncidentStatus.DIAGNOSED,
            IncidentStatus.AWAITING_APPROVAL, IncidentStatus.IN_PROGRESS);

    private final MachineRepository machines;
    private final SensorReadingRepository readings;
    private final IncidentRepository incidents;
    private final IncidentEventPublisher incidentEvents;

    public SensorReadingService(MachineRepository machines, SensorReadingRepository readings,
                                IncidentRepository incidents, IncidentEventPublisher incidentEvents) {
        this.machines = machines;
        this.readings = readings;
        this.incidents = incidents;
        this.incidentEvents = incidentEvents;
    }

    @Transactional
    public SensorIngestionResponse ingest(CustomUserDetails principal, Long machineId, SensorReadingRequest request) {
        Machine machine = machines.findByIdAndOrganizationIdForUpdate(machineId, principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found"));
        Instant recordedAt = request.recordedAt() == null ? Instant.now() : request.recordedAt();
        if (recordedAt.isAfter(Instant.now().plus(Duration.ofMinutes(5)))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reading timestamp cannot be more than five minutes in the future");
        }

        if (readings.existsByMachineIdAndRecordedAt(machineId, recordedAt))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A reading already exists for this machine timestamp");
        SensorReading reading = new SensorReading();
        reading.setMachine(machine);
        reading.setTemperature(request.temperature());
        reading.setVibration(request.vibration());
        reading.setOperatingHours(request.operatingHours());
        reading.setNoiseLevel(request.noiseLevel());
        reading.setRecordedAt(recordedAt);
        reading = readings.save(reading);

        List<Abnormality> abnormalities = findAbnormalities(machine, request);
        if (abnormalities.isEmpty()) {
            return new SensorIngestionResponse(toResponse(reading), false, List.of(), null);
        }

        IncidentSeverity severity = abnormalities.stream()
                .map(Abnormality::severity)
                .max(Enum::compareTo).orElse(IncidentSeverity.MEDIUM);
        List<String> details = abnormalities.stream().map(Abnormality::detail).toList();
        String description = "Configured operating limits were exceeded. " + String.join("; ", details);

        Incident incident = incidents.findFirstByMachineIdAndStatusInOrderByDetectedAtDesc(machineId, ACTIVE_STATUSES)
                .orElse(null);
        if (incident == null) {
            incident = new Incident();
            incident.setMachine(machine);
            incident.setManualReport(false);
            incident.setTitle("Automatic sensor alert");
            incident.setDescription(description);
            incident.setSymptoms(String.join("; ", details));
            incident.setSeverity(severity);
            incident.setStatus(IncidentStatus.OPEN);
            incident.setDetectedAt(recordedAt);
            incident.setObservedTemperature(request.temperature());
            incident.setObservedVibration(request.vibration());
            incident.setObservedOperatingHours(request.operatingHours());
            incident.setObservedNoiseLevel(request.noiseLevel());
            IncidentStatusHistory initialHistory = new IncidentStatusHistory();
            initialHistory.setIncident(incident);
            initialHistory.setFromStatus(null);
            initialHistory.setToStatus(IncidentStatus.OPEN);
            initialHistory.setChangedAt(Instant.now());
            incident.getStatusHistory().add(initialHistory);
            incident = incidents.save(incident);
            incidentEvents.publishAfterCommit(IncidentCreatedEvent.from(machine.getOrganization().getId(), machine.getId(),
                    incident.getId(), incident.getSeverity(), incident.getDetectedAt(), request.temperature(),
                    request.vibration(), request.operatingHours(), request.noiseLevel()));
        } else {
            incident.setDescription(description);
            incident.setSymptoms(String.join("; ", details));
            if (severity.compareTo(incident.getSeverity()) > 0) incident.setSeverity(severity);
            incident.setObservedTemperature(request.temperature());
            incident.setObservedVibration(request.vibration());
            incident.setObservedOperatingHours(request.operatingHours());
            incident.setObservedNoiseLevel(request.noiseLevel());
        }

        updateMachineStatus(machine, severity);
        return new SensorIngestionResponse(toResponse(reading), true,
                details, toSummary(incident));
    }

    /** MQTT readings use the same tenant checked persistence and incident workflow as authenticated API readings. */
    @Transactional
    public SensorIngestionResponse ingestTelemetry(Long organizationId, Long machineId, String deviceKey,
                                                    SensorReadingRequest request) {
        Machine machine = machines.findByIdAndOrganizationIdForUpdate(machineId, organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Machine does not belong to topic organization"));
        if (machine.getTelemetryDeviceKey() == null || deviceKey == null
                || !java.security.MessageDigest.isEqual(machine.getTelemetryDeviceKey().getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    deviceKey.getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Invalid telemetry device key");
        }
        Instant recordedAt = request.recordedAt() == null ? Instant.now() : request.recordedAt();
        if (recordedAt.isAfter(Instant.now().plus(Duration.ofMinutes(5))))
            throw new IllegalArgumentException("Reading timestamp is too far in the future");
        if (readings.existsByMachineIdAndRecordedAt(machineId, recordedAt)) {
            return new SensorIngestionResponse(null, false, List.of(), null);
        }
        SensorReading reading = new SensorReading();
        reading.setMachine(machine);
        reading.setTemperature(request.temperature());
        reading.setVibration(request.vibration());
        reading.setOperatingHours(request.operatingHours());
        reading.setNoiseLevel(request.noiseLevel());
        reading.setRecordedAt(recordedAt);
        reading = readings.save(reading);
        List<Abnormality> abnormalities = findAbnormalities(machine, request);
        if (abnormalities.isEmpty()) return new SensorIngestionResponse(toResponse(reading), false, List.of(), null);

        IncidentSeverity severity = abnormalities.stream().map(Abnormality::severity).max(Enum::compareTo).orElse(IncidentSeverity.MEDIUM);
        List<String> details = abnormalities.stream().map(Abnormality::detail).toList();
        String description = "Configured operating limits were exceeded. " + String.join("; ", details);
        Incident incident = incidents.findFirstByMachineIdAndStatusInOrderByDetectedAtDesc(machineId, ACTIVE_STATUSES).orElse(null);
        if (incident == null) {
            incident = new Incident();
            incident.setMachine(machine);
            incident.setManualReport(false);
            incident.setTitle("Automatic sensor alert");
            incident.setDescription(description);
            incident.setSymptoms(String.join("; ", details));
            incident.setSeverity(severity);
            incident.setStatus(IncidentStatus.OPEN);
            incident.setDetectedAt(recordedAt);
            incident.setObservedTemperature(request.temperature());
            incident.setObservedVibration(request.vibration());
            incident.setObservedOperatingHours(request.operatingHours());
            incident.setObservedNoiseLevel(request.noiseLevel());
            IncidentStatusHistory history = new IncidentStatusHistory();
            history.setIncident(incident);
            history.setFromStatus(null);
            history.setToStatus(IncidentStatus.OPEN);
            history.setChangedAt(Instant.now());
            incident.getStatusHistory().add(history);
            incident = incidents.save(incident);
            incidentEvents.publish(IncidentCreatedEvent.from(organizationId, machineId, incident.getId(), severity,
                    recordedAt, request.temperature(), request.vibration(), request.operatingHours(), request.noiseLevel()));
        } else {
            incident.setDescription(description);
            incident.setSymptoms(String.join("; ", details));
            if (severity.compareTo(incident.getSeverity()) > 0) incident.setSeverity(severity);
            incident.setObservedTemperature(request.temperature());
            incident.setObservedVibration(request.vibration());
            incident.setObservedOperatingHours(request.operatingHours());
            incident.setObservedNoiseLevel(request.noiseLevel());
        }
        updateMachineStatus(machine, severity);
        return new SensorIngestionResponse(toResponse(reading), true, details, toSummary(incident));
    }

    @Transactional(readOnly = true)
    public Page<SensorReadingResponse> history(CustomUserDetails principal, Long machineId, Pageable pageable) {
        if (pageable.getPageSize() > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page size cannot exceed " + MAX_PAGE_SIZE);
        }
        machines.findByIdAndOrganizationId(machineId, principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found"));
        return readings.findAllByMachineIdOrderByRecordedAtDesc(machineId, pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public Page<practice.Dto.IncidentResponse> monitoringIncidents(CustomUserDetails principal, Long machineId, Pageable pageable) {
        if (pageable.getPageSize() > MAX_PAGE_SIZE) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page size cannot exceed " + MAX_PAGE_SIZE);
        machines.findByIdAndOrganizationId(machineId, principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found"));
        return incidents.findAllByMachineIdOrderByDetectedAtDesc(machineId, pageable).map(this::toIncidentResponse);
    }

    private practice.Dto.IncidentResponse toIncidentResponse(Incident incident) {
        return new practice.Dto.IncidentResponse(incident.getId(), incident.getMachine().getId(), incident.getMachine().getName(),
                incident.getMachine().getMachineCode(), incident.getTitle(), incident.getDescription(), incident.getSymptoms(),
                null, incident.isManualReport(), incident.getObservedTemperature(), incident.getObservedVibration(),
                incident.getObservedOperatingHours(), incident.getObservedNoiseLevel(), incident.getSeverity(), incident.getStatus(),
                incident.getDiagnosisStatus(), incident.getDetectedAt(), incident.getResolvedAt(), incident.getCreatedAt(), incident.getUpdatedAt());
    }

    private List<Abnormality> findAbnormalities(Machine machine, SensorReadingRequest reading) {
        Map<String, BigDecimal> values = new LinkedHashMap<>();
        values.put("TEMPERATURE", reading.temperature());
        values.put("VIBRATION", reading.vibration());
        values.put("OPERATING_HOURS", reading.operatingHours());
        if (reading.noiseLevel() != null) values.put("NOISE_LEVEL", reading.noiseLevel());

        List<Abnormality> findings = new ArrayList<>();
        for (MachineOperatingLimit limit : machine.getOperatingLimits()) {
            BigDecimal value = values.get(limit.getParameterKey());
            if (value == null) continue;
            if (limit.getMinimumValue() != null && value.compareTo(limit.getMinimumValue()) < 0) {
                BigDecimal gap = limit.getMinimumValue().subtract(value);
                findings.add(new Abnormality(severityFor(gap, limit.getMinimumValue()),
                        limit.getParameterKey() + " " + value + " is below minimum " + limit.getMinimumValue()));
            }
            if (limit.getMaximumValue() != null && value.compareTo(limit.getMaximumValue()) > 0) {
                BigDecimal gap = value.subtract(limit.getMaximumValue());
                findings.add(new Abnormality(severityFor(gap, limit.getMaximumValue()),
                        limit.getParameterKey() + " " + value + " is above maximum " + limit.getMaximumValue()));
            }
        }
        return findings;
    }

    private IncidentSeverity severityFor(BigDecimal gap, BigDecimal bound) {
        BigDecimal baseline = bound.abs().max(BigDecimal.ONE);
        int percentComparedToBaseline = gap.multiply(BigDecimal.valueOf(100)).compareTo(baseline.multiply(BigDecimal.valueOf(25)));
        if (percentComparedToBaseline >= 0) return IncidentSeverity.CRITICAL;
        if (gap.multiply(BigDecimal.valueOf(100)).compareTo(baseline.multiply(BigDecimal.TEN)) >= 0) {
            return IncidentSeverity.HIGH;
        }
        return IncidentSeverity.MEDIUM;
    }

    private void updateMachineStatus(Machine machine, IncidentSeverity severity) {
        if (machine.getStatus() == MachineStatus.OFFLINE || machine.getStatus() == MachineStatus.UNDER_MAINTENANCE) return;
        if (severity == IncidentSeverity.CRITICAL) machine.setStatus(MachineStatus.CRITICAL);
        else if (machine.getStatus() == MachineStatus.OPERATIONAL) machine.setStatus(MachineStatus.WARNING);
    }

    private SensorReadingResponse toResponse(SensorReading reading) {
        return new SensorReadingResponse(reading.getId(), reading.getMachine().getId(), reading.getTemperature(),
                reading.getVibration(), reading.getOperatingHours(), reading.getNoiseLevel(), reading.getRecordedAt());
    }

    private IncidentSummary toSummary(Incident incident) {
        return new IncidentSummary(incident.getId(), incident.getTitle(), incident.getSeverity(),
                incident.getStatus(), incident.getDetectedAt());
    }

    private record Abnormality(IncidentSeverity severity, String detail) { }
}

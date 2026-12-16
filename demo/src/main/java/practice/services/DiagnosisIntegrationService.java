package practice.services;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;

import practice.Dto.DiagnosisContextResponse;
import practice.Dto.DiagnosisFailureRequest;
import practice.Dto.DiagnosisRecordResponse;
import practice.Dto.MachineOperatingLimitResponse;
import practice.Repository.IncidentDiagnosisRepository;
import practice.Repository.IncidentRepository;
import practice.Repository.MaintenanceRecordRepository;
import practice.Repository.SensorReadingRepository;
import practice.entity.DiagnosisProcessingStatus;
import practice.entity.Incident;
import practice.entity.IncidentDiagnosis;
import practice.entity.IncidentSeverity;
import practice.security.CustomUserDetails;

@Service
public class DiagnosisIntegrationService {
    private static final Logger log = LoggerFactory.getLogger(DiagnosisIntegrationService.class);
    private static final Set<String> DIAGNOSIS_STATUSES = Set.of("REQUIRES_INSPECTION", "INSUFFICIENT_EVIDENCE");

    private final IncidentRepository incidents;
    private final IncidentDiagnosisRepository diagnoses;
    private final SensorReadingRepository readings;
    private final MaintenanceRecordRepository maintenance;

    public DiagnosisIntegrationService(IncidentRepository incidents, IncidentDiagnosisRepository diagnoses,
            SensorReadingRepository readings, MaintenanceRecordRepository maintenance) {
        this.incidents = incidents;
        this.diagnoses = diagnoses;
        this.readings = readings;
        this.maintenance = maintenance;
    }

    @Transactional
    public DiagnosisContextResponse context(Long incidentId, String correlationId) {
        Incident incident = findIncidentForUpdate(incidentId);
        String idempotencyKey = idempotencyKey(incidentId);
        boolean alreadyProcessed = diagnoses.findByIncidentIdAndIdempotencyKey(incidentId, idempotencyKey).isPresent();
        if (!alreadyProcessed) {
            incident.setDiagnosisStatus(DiagnosisProcessingStatus.PROCESSING);
            incident.setDiagnosisUpdatedAt(Instant.now());
        }

        var machine = incident.getMachine();
        var reading = incident.isManualReport() ? null : readings.findFirstByMachineIdAndRecordedAtLessThanEqualOrderByRecordedAtDesc(
                machine.getId(), incident.getDetectedAt()).orElse(null);
        var readingDto = new DiagnosisContextResponse.SensorReadings(
                incident.isManualReport() ? incident.getObservedTemperature() : reading == null ? null : reading.getTemperature(),
                incident.isManualReport() ? incident.getObservedVibration() : reading == null ? null : reading.getVibration(),
                incident.isManualReport() ? incident.getObservedOperatingHours() : reading == null ? null : reading.getOperatingHours(),
                incident.isManualReport() ? incident.getObservedNoiseLevel() : reading == null ? null : reading.getNoiseLevel());
        List<MachineOperatingLimitResponse> limits = machine.getOperatingLimits().stream()
                .map(limit -> new MachineOperatingLimitResponse(limit.getParameterKey(), limit.getMinimumValue(),
                        limit.getMaximumValue(), limit.getUnit())).toList();
        List<DiagnosisContextResponse.MaintenanceContext> records = maintenance
                .findMachineHistoryBefore(machine.getId(), machine.getOrganization().getId(), incident.getDetectedAt(),
                        PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "performedAt")))
                .getContent().stream().map(record -> new DiagnosisContextResponse.MaintenanceContext(
                        record.getId(), record.getPerformedAt(), record.getMaintenanceType().name(),
                        record.getDescription(), record.getRemarks())).toList();
        log.info("Diagnosis context served incidentId={} organizationId={} machineId={} alreadyProcessed={} correlationId={}",
                incidentId, machine.getOrganization().getId(), machine.getId(), alreadyProcessed, correlationId);
        return new DiagnosisContextResponse(incident.getId(), machine.getOrganization().getId(), machine.getId(),
                incident.getTitle(), incident.getDescription(), incident.getSymptoms(), incident.getSeverity().name(), incident.getDetectedAt(),
                readingDto, new DiagnosisContextResponse.MachineContext(machine.getId(),
                        machine.getOrganization().getId(), machine.getName(), machine.getMachineCode(),
                        machine.getMachineType(), machine.getManufacturer(), machine.getModelNumber(), limits),
                records, alreadyProcessed);
    }

    @Transactional
    public DiagnosisRecordResponse save(Long incidentId, JsonNode diagnosis, String correlationId) {
        Incident incident = findIncidentForUpdate(incidentId);
        validateDiagnosis(incident, diagnosis);
        String key = diagnosis.path("idempotencyKey").asText();
        var existing = diagnoses.findByIncidentIdAndIdempotencyKey(incidentId, key);
        if (existing.isPresent()) return toResponse(existing.get());
        int requestedVersion = Integer.parseInt(key.substring(key.lastIndexOf('v') + 1));
        if (requestedVersion != diagnoses.findMaxVersion(incidentId) + 1)
            badDiagnosis("Diagnosis version must be the next incident version");

        IncidentDiagnosis record = new IncidentDiagnosis();
        record.setIncident(incident);
        record.setVersion(diagnoses.findMaxVersion(incidentId) + 1);
        record.setIdempotencyKey(key);
        record.setStatus(diagnosis.path("status").asText());
        record.setDiagnosis(toDiagnosisMap(diagnosis));
        record.setCreatedAt(Instant.now());
        record = diagnoses.saveAndFlush(record);
        incident.setDiagnosisStatus(diagnosis.path("requiresHumanApproval").asBoolean()
                ? DiagnosisProcessingStatus.REQUIRES_REVIEW : DiagnosisProcessingStatus.COMPLETED);
        incident.setDiagnosisUpdatedAt(Instant.now());
        log.info("Diagnosis persisted incidentId={} version={} status={} correlationId={}", incidentId,
                record.getVersion(), incident.getDiagnosisStatus(), correlationId);
        return toResponse(record);
    }

    @Transactional
    public void fail(Long incidentId, DiagnosisFailureRequest request, String correlationId) {
        Incident incident = findIncidentForUpdate(incidentId);
        if (diagnoses.findTopByIncidentIdOrderByVersionDesc(incidentId).isEmpty()) {
            incident.setDiagnosisStatus(DiagnosisProcessingStatus.FAILED);
            incident.setDiagnosisUpdatedAt(Instant.now());
        }
        log.warn("Diagnosis processing failed incidentId={} code={} correlationId={}", incidentId,
                request.failureCode(), correlationId);
    }

    @Transactional(readOnly = true)
    public DiagnosisRecordResponse latest(CustomUserDetails principal, Long incidentId) {
        Incident incident = incidents.findByIdAndOrganizationId(incidentId, principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found"));
        return diagnoses.findTopByIncidentIdOrderByVersionDesc(incident.getId()).map(this::toResponse).orElse(null);
    }

    @Scheduled(cron = "${factoryops.diagnosis.stale-processing-cron:0 */5 * * * *}")
    @Transactional
    public void failStaleProcessing() {
        Instant cutoff = Instant.now().minus(Duration.ofMinutes(15));
        int count = incidents.markStaleDiagnosesFailed(cutoff);
        if (count > 0) log.warn("Marked stale diagnosis workflows failed count={}", count);
    }

    private Incident findIncidentForUpdate(Long incidentId) {
        return incidents.findByIdForDiagnosisUpdate(incidentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found"));
    }

    private String idempotencyKey(Long incidentId) { return "diagnosis:incident:" + incidentId + ":v1"; }

    private void validateDiagnosis(Incident incident, JsonNode value) {
        Long incidentId = incident.getId();
        if (value == null || !value.isObject()) badDiagnosis("Diagnosis result must be a JSON object");
        if (value.toString().length() > 200_000) badDiagnosis("Diagnosis result is too large");
        if (!value.path("incidentId").canConvertToLong() || value.path("incidentId").asLong() != incidentId)
            badDiagnosis("Diagnosis incidentId does not match path");
        String key = value.path("idempotencyKey").asText();
        if (!key.matches("diagnosis:incident:" + incidentId + ":v[1-9][0-9]{0,5}"))
            badDiagnosis("Invalid diagnosis idempotency key");
        if (!DIAGNOSIS_STATUSES.contains(value.path("status").asText())) badDiagnosis("Invalid diagnosis status");
        IncidentSeverity submittedSeverity;
        try { submittedSeverity = IncidentSeverity.valueOf(value.path("severity").asText()); }
        catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid incident severity");
        }
        if (submittedSeverity != incident.getSeverity())
            badDiagnosis("Diagnosis severity does not match incident");
        if (!value.path("requiresHumanApproval").isBoolean() || !value.path("requiresHumanApproval").asBoolean())
            badDiagnosis("Diagnosis must require human approval");
        if (value.path("summary").asText().isBlank() || value.path("summary").asText().length() > 1500)
            badDiagnosis("Invalid diagnosis summary");
        JsonNode causes = value.path("possibleCauses");
        JsonNode checks = value.path("recommendedChecks");
        JsonNode actions = value.path("recommendedActions");
        JsonNode evidence = value.path("supportingEvidence");
        JsonNode references = value.path("references");
        if (!causes.isArray() || causes.size() > 5 || !checks.isArray() || checks.size() > 10
                || !actions.isArray() || actions.size() > 10 || !evidence.isArray() || evidence.size() > 40
                || !references.isArray() || references.size() > 40
                || !isTextList(checks, 0, 10, 500) || !isTextList(actions, 0, 10, 500)
                || !isTextList(evidence, 0, 40, 4000)
                || !isTextList(value.path("missingInformation"), 0, 30, 500))
            badDiagnosis("Diagnosis lists are missing, invalid, or too large");
        boolean insufficient = value.path("status").asText().equals("INSUFFICIENT_EVIDENCE");
        if ((insufficient && !causes.isEmpty()) || (!insufficient && causes.isEmpty()))
            badDiagnosis("Diagnosis status and possible causes are inconsistent");
        for (JsonNode cause : causes) {
            if (cause.path("cause").asText().isBlank() || cause.path("explanation").asText().isBlank()
                    || cause.path("cause").asText().length() > 240 || cause.path("explanation").asText().length() > 1500
                    || !cause.path("confidence").isNumber() || cause.path("confidence").asDouble() < 0
                    || cause.path("confidence").asDouble() > 1 || !cause.path("supportingEvidence").isArray()
                    || !isTextList(cause.path("supportingEvidence"), 1, 8, 4000)
                    || !isTextList(cause.path("contradictingOrMissingEvidence"), 0, 8, 500)
                    || !cause.path("sources").isArray() || cause.path("sources").isEmpty()
                    || cause.path("sources").size() > 8)
                badDiagnosis("Invalid possible cause");
            for (JsonNode source : cause.path("sources")) validateSource(source);
        }
        for (JsonNode source : references) validateSource(source);
    }

    private boolean isTextList(JsonNode value, int minimum, int maximum, int textLimit) {
        if (!value.isArray() || value.size() < minimum || value.size() > maximum) return false;
        for (JsonNode item : value) {
            if (!item.isTextual() || item.asText().isBlank() || item.asText().length() > textLimit) return false;
        }
        return true;
    }

    private void validateSource(JsonNode source) {
        Set<String> kinds = Set.of("SENSOR", "OPERATING_LIMIT", "MANUAL", "MAINTENANCE");
        if (!source.isObject() || source.path("evidenceId").asText().isBlank()
                || source.path("evidenceId").asText().length() > 200
                || !kinds.contains(source.path("sourceType").asText())
                || source.path("title").asText().isBlank() || source.path("title").asText().length() > 512
                || source.path("source").asText().isBlank() || source.path("source").asText().length() > 1000)
            badDiagnosis("Invalid diagnosis source reference");
        JsonNode documentId = source.path("documentId");
        if (!documentId.isMissingNode() && !documentId.isNull()
                && (!documentId.isTextual() || documentId.asText().isBlank() || documentId.asText().length() > 256))
            badDiagnosis("Invalid source document ID");
        JsonNode pageStart = source.path("pageStart");
        JsonNode pageEnd = source.path("pageEnd");
        if (!pageStart.isMissingNode() && !pageStart.isNull()
                && (!pageStart.canConvertToInt() || pageStart.asInt() < 1)) badDiagnosis("Invalid source page");
        if (!pageEnd.isMissingNode() && !pageEnd.isNull()
                && (!pageEnd.canConvertToInt() || pageEnd.asInt() < 1
                    || (!pageStart.isMissingNode() && !pageStart.isNull() && pageEnd.asInt() < pageStart.asInt())))
            badDiagnosis("Invalid source page range");
        if (!documentId.isMissingNode() && !documentId.isNull()
                && (pageStart.isMissingNode() || pageStart.isNull())) badDiagnosis("Document reference requires a page");
    }

    private void badDiagnosis(String message) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }

    private DiagnosisRecordResponse toResponse(IncidentDiagnosis record) {
        return new DiagnosisRecordResponse(record.getId(), record.getVersion(), record.getStatus(),
                record.getCreatedAt(), record.getDiagnosis());
    }

    private Map<String, Object> toDiagnosisMap(JsonNode diagnosis) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().readValue(diagnosis.toString(),
                    new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalArgumentException("Diagnosis payload is not valid JSON", ex);
        }
    }
}

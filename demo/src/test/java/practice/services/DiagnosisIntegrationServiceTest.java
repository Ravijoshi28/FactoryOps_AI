package practice.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import practice.Repository.IncidentDiagnosisRepository;
import practice.Repository.IncidentRepository;
import practice.Repository.MaintenanceRecordRepository;
import practice.Repository.SensorReadingRepository;
import practice.entity.DiagnosisProcessingStatus;
import practice.entity.Incident;
import practice.entity.IncidentDiagnosis;
import practice.entity.IncidentSeverity;
import practice.entity.Organization;
import practice.entity.User;
import practice.security.CustomUserDetails;

@ExtendWith(MockitoExtension.class)
class DiagnosisIntegrationServiceTest {
    @Mock IncidentRepository incidents;
    @Mock IncidentDiagnosisRepository diagnoses;
    @Mock SensorReadingRepository readings;
    @Mock MaintenanceRecordRepository maintenance;
    @InjectMocks DiagnosisIntegrationService service;

    private JsonNode valid;

    @BeforeEach
    void setUp() throws Exception {
        valid = JsonMapper.builder().build().readTree("""
                {"incidentId":41,"idempotencyKey":"diagnosis:incident:41:v1","status":"REQUIRES_INSPECTION",
                 "severity":"HIGH","summary":"Inspect the machine.","possibleCauses":[
                   {"cause":"Bearing wear","confidence":0.7,"explanation":"Vibration is high.",
                    "supportingEvidence":["Reading exceeds limit."],"contradictingOrMissingEvidence":[],"sources":[
                      {"evidenceId":"sensor:vibration","sourceType":"SENSOR","title":"Sensor",
                       "source":"Measured vibration: 8.2 mm/s.","documentId":null,"pageStart":null,"pageEnd":null}]}],
                 "supportingEvidence":["Reading exceeds limit."],"recommendedChecks":["Inspect bearing."],
                 "recommendedActions":["Arrange technician inspection."],"references":[],
                 "missingInformation":[],"requiresHumanApproval":true}
                """);
    }

    @Test
    void savesDiagnosisAsNextVersionAndRequiresReview() {
        Incident incident = new Incident();
        incident.setId(41L);
        incident.setSeverity(IncidentSeverity.HIGH);
        when(incidents.findByIdForDiagnosisUpdate(41L)).thenReturn(Optional.of(incident));
        when(diagnoses.findByIncidentIdAndIdempotencyKey(41L, "diagnosis:incident:41:v1"))
                .thenReturn(Optional.empty());
        when(diagnoses.findMaxVersion(41L)).thenReturn(0);
        when(diagnoses.saveAndFlush(any(IncidentDiagnosis.class))).thenAnswer(call -> call.getArgument(0));

        var response = service.save(41L, valid, "correlation-41");

        assertEquals(1, response.version());
        assertEquals(DiagnosisProcessingStatus.REQUIRES_REVIEW, incident.getDiagnosisStatus());
        verify(diagnoses).saveAndFlush(any(IncidentDiagnosis.class));
    }

    @Test
    void duplicateIdempotencyKeyReturnsOriginalRecordWithoutWritingAgain() throws Exception {
        Incident incident = new Incident();
        incident.setId(41L);
        incident.setSeverity(IncidentSeverity.HIGH);
        IncidentDiagnosis existing = new IncidentDiagnosis();
        existing.setId(9L);
        existing.setVersion(1);
        existing.setStatus("REQUIRES_INSPECTION");
        existing.setIdempotencyKey("diagnosis:incident:41:v1");
        existing.setCreatedAt(Instant.now());
        existing.setDiagnosis(new com.fasterxml.jackson.databind.ObjectMapper().readValue(valid.toString(),
                new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String, Object>>() {}));
        when(incidents.findByIdForDiagnosisUpdate(41L)).thenReturn(Optional.of(incident));
        when(diagnoses.findByIncidentIdAndIdempotencyKey(41L, "diagnosis:incident:41:v1"))
                .thenReturn(Optional.of(existing));

        var response = service.save(41L, valid, "duplicate-delivery");

        assertEquals(9L, response.id());
        verify(diagnoses, never()).saveAndFlush(any());
    }

    @Test
    void newIdempotencyKeyCreatesAnImmutableNextVersion() throws Exception {
        Incident incident = new Incident();
        incident.setId(41L);
        incident.setSeverity(IncidentSeverity.HIGH);
        JsonNode secondVersion = JsonMapper.builder().build().readTree(valid.toString().replace(
                "diagnosis:incident:41:v1", "diagnosis:incident:41:v2"));
        when(incidents.findByIdForDiagnosisUpdate(41L)).thenReturn(Optional.of(incident));
        when(diagnoses.findByIncidentIdAndIdempotencyKey(41L, "diagnosis:incident:41:v2"))
                .thenReturn(Optional.empty());
        when(diagnoses.findMaxVersion(41L)).thenReturn(1);
        when(diagnoses.saveAndFlush(any(IncidentDiagnosis.class))).thenAnswer(call -> call.getArgument(0));

        var response = service.save(41L, secondVersion, "reprocess-41");

        assertEquals(2, response.version());
        verify(diagnoses).saveAndFlush(any(IncidentDiagnosis.class));
    }

    @Test
    void userCannotFetchDiagnosisForAnotherOrganizationIncident() {
        Organization organization = new Organization();
        organization.setId(5L);
        User user = new User();
        user.setOrganization(organization);
        CustomUserDetails principal = new CustomUserDetails(user);
        when(incidents.findByIdAndOrganizationId(41L, 5L)).thenReturn(Optional.empty());

        assertThrows(ResponseStatusException.class, () -> service.latest(principal, 41L));
    }
}

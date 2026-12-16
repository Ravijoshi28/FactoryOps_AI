package practice.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;

import jakarta.validation.Valid;
import practice.Dto.DiagnosisContextResponse;
import practice.Dto.DiagnosisFailureRequest;
import practice.Dto.DiagnosisRecordResponse;
import practice.security.CustomUserDetails;
import practice.services.DiagnosisIntegrationService;
import practice.services.IncidentService;

@RestController
@RequestMapping("/api/v1")
public class DiagnosisIntegrationController {
    private final DiagnosisIntegrationService diagnoses;
    public DiagnosisIntegrationController(DiagnosisIntegrationService diagnoses) { this.diagnoses = diagnoses; }

    @GetMapping("/internal/diagnosis/incidents/{incidentId}/context")
    public DiagnosisContextResponse context(@PathVariable Long incidentId,
            @RequestHeader(value = "X-Correlation-ID", required = false) String correlationId) {
        return diagnoses.context(incidentId, correlation(correlationId));
    }

    @PostMapping("/internal/diagnosis/incidents/{incidentId}/diagnoses")
    public DiagnosisRecordResponse save(@PathVariable Long incidentId, @RequestBody JsonNode result,
            @RequestHeader(value = "X-Correlation-ID", required = false) String correlationId) {
        return diagnoses.save(incidentId, result, correlation(correlationId));
    }

    @PostMapping("/internal/diagnosis/incidents/{incidentId}/failure")
    public void fail(@PathVariable Long incidentId, @Valid @RequestBody DiagnosisFailureRequest request,
            @RequestHeader(value = "X-Correlation-ID", required = false) String correlationId) {
        diagnoses.fail(incidentId, request, correlation(correlationId));
    }

    @GetMapping("/incidents/{incidentId}/diagnosis")
    public ResponseEntity<DiagnosisRecordResponse> latest(@AuthenticationPrincipal CustomUserDetails principal,
                                                          @PathVariable Long incidentId) {
        DiagnosisRecordResponse result = diagnoses.latest(principal, incidentId);
        return result == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(result);
    }

    private String correlation(String value) {
        if (value == null || value.isBlank()) return UUID.randomUUID().toString();
        if (value.length() > 128) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid correlation ID");
        return value;
    }
}

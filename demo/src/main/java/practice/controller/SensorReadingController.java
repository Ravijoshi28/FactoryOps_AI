package practice.controller;

import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import practice.Dto.SensorIngestionResponse;
import practice.Dto.SensorReadingRequest;
import practice.Dto.SensorReadingResponse;
import practice.security.CustomUserDetails;
import practice.services.SensorReadingService;

@RestController
@RequestMapping("/api/v1/machines/{machineId}/sensor-readings")
public class SensorReadingController {
    private final SensorReadingService service;

    public SensorReadingController(SensorReadingService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SensorIngestionResponse ingest(@AuthenticationPrincipal CustomUserDetails principal,
                                          @PathVariable Long machineId,
                                          @Valid @RequestBody SensorReadingRequest request) {
        return service.ingest(principal, machineId, request);
    }

    @GetMapping
    public Page<SensorReadingResponse> history(@AuthenticationPrincipal CustomUserDetails principal,
                                               @PathVariable Long machineId,
                                               @PageableDefault(size = 50) Pageable pageable) {
        return service.history(principal, machineId, pageable);
    }

    @GetMapping("/incidents")
    public Page<practice.Dto.IncidentResponse> incidents(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long machineId, @PageableDefault(size = 20) Pageable pageable) {
        return service.monitoringIncidents(principal, machineId, pageable);
    }
}

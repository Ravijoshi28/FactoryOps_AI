package practice.controller;

import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.http.HttpStatus;

import practice.Dto.IncidentDetailResponse;
import practice.Dto.IncidentCreateRequest;
import practice.Dto.IncidentResponse;
import practice.Dto.IncidentStatusUpdateRequest;
import practice.entity.IncidentSeverity;
import practice.entity.IncidentStatus;
import practice.security.CustomUserDetails;
import practice.services.IncidentService;

@RestController
@RequestMapping("/api/v1")
public class IncidentController {
    private final IncidentService service;

    public IncidentController(IncidentService service) { this.service = service; }

    @PostMapping("/incidents")
    @ResponseStatus(HttpStatus.CREATED)
    public IncidentResponse create(@AuthenticationPrincipal CustomUserDetails principal,
                                   @Valid @RequestBody IncidentCreateRequest request) {
        return service.create(principal, request);
    }

    @GetMapping("/incidents")
    public Page<IncidentResponse> list(@AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(required = false) IncidentStatus status,
            @RequestParam(required = false) IncidentSeverity severity,
            @RequestParam(required = false) Long machineId,
            @PageableDefault(size = 20, sort = "detectedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return service.list(principal, machineId, status, severity, pageable);
    }

    @GetMapping("/machines/{machineId}/incidents")
    public Page<IncidentResponse> byMachine(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long machineId,
            @RequestParam(required = false) IncidentStatus status,
            @RequestParam(required = false) IncidentSeverity severity,
            @PageableDefault(size = 20, sort = "detectedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return service.list(principal, machineId, status, severity, pageable);
    }

    @GetMapping("/incidents/{incidentId}")
    public IncidentDetailResponse get(@AuthenticationPrincipal CustomUserDetails principal,
                                      @PathVariable Long incidentId) {
        return service.get(principal, incidentId);
    }

    @PatchMapping("/incidents/{incidentId}/status")
    public IncidentResponse updateStatus(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long incidentId, @Valid @RequestBody IncidentStatusUpdateRequest request) {
        return service.updateStatus(principal, incidentId, request);
    }
}

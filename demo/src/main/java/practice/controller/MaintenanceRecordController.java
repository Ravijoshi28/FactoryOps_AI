package practice.controller;

import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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

import practice.Dto.MaintenanceRecordCreateRequest;
import practice.Dto.MaintenanceRecordResponse;
import practice.security.CustomUserDetails;
import practice.services.MaintenanceRecordService;

@RestController
@RequestMapping("/api/v1")
public class MaintenanceRecordController {
    private final MaintenanceRecordService service;

    public MaintenanceRecordController(MaintenanceRecordService service) { this.service = service; }

    @PostMapping("/maintenance-records")
    @ResponseStatus(HttpStatus.CREATED)
    public MaintenanceRecordResponse create(@AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody MaintenanceRecordCreateRequest request) {
        return service.create(principal, request);
    }

    @GetMapping("/machines/{machineId}/maintenance-records")
    public Page<MaintenanceRecordResponse> history(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long machineId,
            @PageableDefault(size = 20, sort = "performedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return service.history(principal, machineId, pageable);
    }
}

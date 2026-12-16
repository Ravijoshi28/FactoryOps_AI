package practice.controller;

import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import practice.Dto.TechnicianAvailabilityUpdateRequest;
import practice.Dto.TechnicianCreateRequest;
import practice.Dto.TechnicianResponse;
import practice.Dto.TechnicianUpdateRequest;
import practice.entity.TechnicianAvailability;
import practice.security.CustomUserDetails;
import practice.services.TechnicianService;

@RestController
@RequestMapping("/api/v1/technicians")
public class TechnicianController {
    private final TechnicianService service;

    public TechnicianController(TechnicianService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TechnicianResponse create(@AuthenticationPrincipal CustomUserDetails principal,
                                     @Valid @RequestBody TechnicianCreateRequest request) {
        return service.create(principal, request);
    }

    @GetMapping
    public Page<TechnicianResponse> list(@AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(required = false) TechnicianAvailability availability,
            @RequestParam(required = false) String skill,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.ASC) Pageable pageable) {
        return service.list(principal, availability, skill, pageable);
    }

    @GetMapping("/available")
    public Page<TechnicianResponse> available(@AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(required = false) String skill,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.ASC) Pageable pageable) {
        return service.list(principal, TechnicianAvailability.AVAILABLE, skill, pageable);
    }

    @GetMapping("/{technicianId}")
    public TechnicianResponse get(@AuthenticationPrincipal CustomUserDetails principal,
                                  @PathVariable Long technicianId) {
        return service.get(principal, technicianId);
    }

    @PutMapping("/{technicianId}")
    public TechnicianResponse update(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long technicianId, @Valid @RequestBody TechnicianUpdateRequest request) {
        return service.update(principal, technicianId, request);
    }

    @PatchMapping("/{technicianId}/availability")
    public TechnicianResponse updateAvailability(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long technicianId, @Valid @RequestBody TechnicianAvailabilityUpdateRequest request) {
        return service.updateAvailability(principal, technicianId, request);
    }
}

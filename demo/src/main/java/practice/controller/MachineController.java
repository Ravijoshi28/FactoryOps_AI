package practice.controller;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.validation.annotation.Validated;

import practice.Dto.MachineCreateRequest;
import practice.Dto.MachineOperatingLimitRequest;
import practice.Dto.MachineResponse;
import practice.Dto.MachineUpdateRequest;
import practice.security.CustomUserDetails;
import practice.services.MachineService;

@RestController
@Validated
@RequestMapping("/api/v1/machines")
public class MachineController {
    private final MachineService service;

    public MachineController(MachineService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MachineResponse create(@AuthenticationPrincipal CustomUserDetails principal,
                                  @Valid @RequestBody MachineCreateRequest request) {
        return service.create(principal, request);
    }

    @PostMapping("/{machineId}/telemetry-device-key")
    public java.util.Map<String, String> rotateTelemetryDeviceKey(@AuthenticationPrincipal CustomUserDetails principal,
                                                                   @PathVariable Long machineId) {
        return java.util.Map.of("deviceKey", service.rotateTelemetryDeviceKey(principal, machineId));
    }

    @GetMapping
    public Page<MachineResponse> list(@AuthenticationPrincipal CustomUserDetails principal,
                                      @PageableDefault(size = 20, sort = "name") Pageable pageable) {
        return service.list(principal, pageable);
    }

    @GetMapping("/{machineId}")
    public MachineResponse get(@AuthenticationPrincipal CustomUserDetails principal,
                               @PathVariable Long machineId) {
        return service.get(principal, machineId);
    }

    @PutMapping("/{machineId}")
    public MachineResponse update(@AuthenticationPrincipal CustomUserDetails principal,
                                  @PathVariable Long machineId,
                                  @Valid @RequestBody MachineUpdateRequest request) {
        return service.update(principal, machineId, request);
    }

    @PutMapping("/{machineId}/operating-limits")
    public MachineResponse replaceOperatingLimits(@AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long machineId,
            @NotNull @Size(max = 100) @RequestBody List<@NotNull @Valid MachineOperatingLimitRequest> limits) {
        return service.replaceOperatingLimits(principal, machineId, limits);
    }
}

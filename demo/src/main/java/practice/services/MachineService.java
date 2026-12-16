package practice.services;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import practice.Dto.MachineCreateRequest;
import practice.Dto.MachineOperatingLimitRequest;
import practice.Dto.MachineOperatingLimitResponse;
import practice.Dto.MachineResponse;
import practice.Dto.MachineUpdateRequest;
import practice.Repository.MachineRepository;
import practice.Repository.OrganizationRepository;
import practice.entity.Machine;
import practice.entity.MachineOperatingLimit;
import practice.entity.MachineStatus;
import practice.entity.OrganizationRole;
import practice.security.CustomUserDetails;

@Service
public class MachineService {
    private static final int MAX_PAGE_SIZE = 100;

    private final MachineRepository machines;
    private final OrganizationRepository organizations;

    public MachineService(MachineRepository machines, OrganizationRepository organizations) {
        this.machines = machines;
        this.organizations = organizations;
    }

    @Transactional
    public MachineResponse create(CustomUserDetails principal, MachineCreateRequest request) {
        requireMachineManager(principal);
        String code = normalizeCode(request.machineCode());
        if (machines.existsByOrganizationIdAndMachineCode(principal.getOrganizationId(), code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A machine with this code already exists in your organization");
        }
        Machine machine = new Machine();
        machine.setName(request.name().trim());
        machine.setMachineCode(code);
        machine.setMachineType(request.machineType().trim());
        machine.setManufacturer(trimToNull(request.manufacturer()));
        machine.setModelNumber(trimToNull(request.modelNumber()));
        machine.setInstallationDate(request.installationDate());
        machine.setStatus(request.status() == null ? MachineStatus.OPERATIONAL : request.status());
        machine.setOrganization(organizations.getReferenceById(principal.getOrganizationId()));
        return toResponse(machines.save(machine));
    }

    @Transactional(readOnly = true)
    public Page<MachineResponse> list(CustomUserDetails principal, Pageable pageable) {
        if (pageable.getPageSize() > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page size cannot exceed " + MAX_PAGE_SIZE);
        }
        return machines.findAllByOrganizationId(principal.getOrganizationId(), pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public MachineResponse get(CustomUserDetails principal, Long machineId) {
        return toResponse(findMachine(machineId, principal.getOrganizationId()));
    }

    @Transactional
    public MachineResponse update(CustomUserDetails principal, Long machineId, MachineUpdateRequest request) {
        requireMachineManager(principal);
        Machine machine = findMachine(machineId, principal.getOrganizationId());
        String code = normalizeCode(request.machineCode());
        if (!code.equals(machine.getMachineCode())
                && machines.existsByOrganizationIdAndMachineCode(principal.getOrganizationId(), code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A machine with this code already exists in your organization");
        }
        machine.setName(request.name().trim());
        machine.setMachineCode(code);
        machine.setMachineType(request.machineType().trim());
        machine.setManufacturer(trimToNull(request.manufacturer()));
        machine.setModelNumber(trimToNull(request.modelNumber()));
        machine.setInstallationDate(request.installationDate());
        machine.setStatus(request.status());
        machines.flush();
        return toResponse(machine);
    }

    @Transactional
    public MachineResponse replaceOperatingLimits(CustomUserDetails principal, Long machineId,
                                                   List<MachineOperatingLimitRequest> requests) {
        requireMachineManager(principal);
        Machine machine = findMachine(machineId, principal.getOrganizationId());
        Set<String> keys = new HashSet<>();
        for (MachineOperatingLimitRequest request : requests) {
            String key = request.parameterKey().trim().toUpperCase(Locale.ROOT);
            if (!keys.add(key)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Operating limit keys must be unique");
            }
            if (request.minimumValue() != null && request.maximumValue() != null
                    && request.minimumValue().compareTo(request.maximumValue()) > 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Minimum value cannot exceed maximum value for " + key);
            }
        }
        machine.getOperatingLimits().clear();
        machine.setUpdatedAt(LocalDateTime.now());
        machines.flush();
        for (MachineOperatingLimitRequest request : requests) {
            MachineOperatingLimit limit = new MachineOperatingLimit();
            limit.setMachine(machine);
            limit.setParameterKey(request.parameterKey().trim().toUpperCase(Locale.ROOT));
            limit.setMinimumValue(request.minimumValue());
            limit.setMaximumValue(request.maximumValue());
            limit.setUnit(trimToNull(request.unit()));
            machine.getOperatingLimits().add(limit);
        }
        machines.flush();
        return toResponse(machine);
    }

    @Transactional
    public String rotateTelemetryDeviceKey(CustomUserDetails principal, Long machineId) {
        requireMachineManager(principal);
        Machine machine = machines.findByIdAndOrganizationIdForUpdate(machineId, principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found"));
        String key = java.util.UUID.randomUUID().toString() + java.util.UUID.randomUUID();
        machine.setTelemetryDeviceKey(key);
        return key;
    }

    private Machine findMachine(Long id, Long organizationId) {
        return machines.findByIdAndOrganizationId(id, organizationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found"));
    }

    private void requireMachineManager(CustomUserDetails principal) {
        String role = principal.getRole();
        if (!OrganizationRole.OWNER.name().equals(role) && !OrganizationRole.ADMIN.name().equals(role)
                && !OrganizationRole.MANAGER.name().equals(role)) {
            throw new AccessDeniedException("Only organization owners, admins, and managers can manage machines");
        }
    }

    private String normalizeCode(String code) { return code.trim().toUpperCase(Locale.ROOT); }
    private String trimToNull(String value) { return value == null || value.isBlank() ? null : value.trim(); }

    private MachineResponse toResponse(Machine machine) {
        List<MachineOperatingLimitResponse> limits = machine.getOperatingLimits().stream()
                .map(limit -> new MachineOperatingLimitResponse(limit.getParameterKey(), limit.getMinimumValue(),
                        limit.getMaximumValue(), limit.getUnit()))
                .toList();
        return new MachineResponse(machine.getId(), machine.getName(), machine.getMachineCode(), machine.getMachineType(),
                machine.getManufacturer(), machine.getModelNumber(), machine.getInstallationDate(), machine.getStatus(),
                limits, machine.getCreatedAt(), machine.getUpdatedAt());
    }
}

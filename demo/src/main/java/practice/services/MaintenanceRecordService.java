package practice.services;

import java.time.Instant;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import practice.Dto.MaintenanceRecordCreateRequest;
import practice.Dto.MaintenanceRecordResponse;
import practice.Repository.IncidentRepository;
import practice.Repository.MachineRepository;
import practice.Repository.MaintenanceRecordRepository;
import practice.Repository.TechnicianRepository;
import practice.Repository.UserRepository;
import practice.entity.Incident;
import practice.entity.Machine;
import practice.entity.MaintenanceRecord;
import practice.entity.OrganizationRole;
import practice.entity.User;
import practice.security.CustomUserDetails;

@Service
public class MaintenanceRecordService {
    private static final int MAX_PAGE_SIZE = 100;

    private final MaintenanceRecordRepository records;
    private final MachineRepository machines;
    private final IncidentRepository incidents;
    private final UserRepository users;
    private final TechnicianRepository technicians;

    public MaintenanceRecordService(MaintenanceRecordRepository records, MachineRepository machines,
                                   IncidentRepository incidents, UserRepository users, TechnicianRepository technicians) {
        this.records = records;
        this.machines = machines;
        this.incidents = incidents;
        this.users = users;
        this.technicians = technicians;
    }

    @Transactional
    public MaintenanceRecordResponse create(CustomUserDetails principal, MaintenanceRecordCreateRequest request) {
        requireMaintenanceRole(principal);
        Long organizationId = principal.getOrganizationId();
        Machine machine = machines.findByIdAndOrganizationId(request.machineId(), organizationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found"));

        Incident incident = null;
        if (request.incidentId() != null) {
            incident = incidents.findByIdAndOrganizationId(request.incidentId(), organizationId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found"));
            if (!incident.getMachine().getId().equals(machine.getId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Incident does not belong to the selected machine");
            }
        }

        User performer;
        if (request.performedByUserId() == null) {
            if (!OrganizationRole.TECHNICIAN.name().equals(principal.getRole())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select a technician who performed the work");
            }
            performer = users.findByIdAndOrganizationId(principal.getId(), organizationId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Technician account not found"));
        } else {
            if (OrganizationRole.TECHNICIAN.name().equals(principal.getRole())
                    && !principal.getId().equals(request.performedByUserId())) {
                throw new AccessDeniedException("Technicians can only record work under their own account");
            }
            performer = users.findByIdAndOrganizationId(request.performedByUserId(), organizationId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Technician account not found"));
            if (performer.getRole() != OrganizationRole.TECHNICIAN) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The selected performer is not a technician");
            }
        }
        if (technicians.findByUserIdAndOrganizationId(performer.getId(), organizationId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The selected performer does not have a technician profile");
        }

        MaintenanceRecord record = new MaintenanceRecord();
        record.setMachine(machine);
        record.setIncident(incident);
        record.setDescription(request.description().trim());
        record.setMaintenanceType(request.maintenanceType());
        record.setPerformedBy(performer);
        record.setPerformedAt(request.performedAt() == null ? Instant.now() : request.performedAt());
        record.setRemarks(request.remarks() == null || request.remarks().isBlank() ? null : request.remarks().trim());
        return toResponse(records.save(record));
    }

    @Transactional(readOnly = true)
    public Page<MaintenanceRecordResponse> history(CustomUserDetails principal, Long machineId, Pageable pageable) {
        if (pageable.getPageSize() > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page size cannot exceed " + MAX_PAGE_SIZE);
        }
        machines.findByIdAndOrganizationId(machineId, principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found"));
        return records.findMachineHistory(machineId, principal.getOrganizationId(), pageable).map(this::toResponse);
    }

    private void requireMaintenanceRole(CustomUserDetails principal) {
        String role = principal.getRole();
        if (!role.equals(OrganizationRole.TECHNICIAN.name()) && !role.equals(OrganizationRole.OWNER.name())
                && !role.equals(OrganizationRole.ADMIN.name()) && !role.equals(OrganizationRole.MANAGER.name())) {
            throw new AccessDeniedException("This role cannot create maintenance records");
        }
    }

    private MaintenanceRecordResponse toResponse(MaintenanceRecord record) {
        return new MaintenanceRecordResponse(record.getId(), record.getMachine().getId(),
                record.getIncident() == null ? null : record.getIncident().getId(), record.getDescription(),
                record.getMaintenanceType(), record.getPerformedBy().getId(), record.getPerformedBy().getName(),
                record.getPerformedAt(), record.getRemarks());
    }
}

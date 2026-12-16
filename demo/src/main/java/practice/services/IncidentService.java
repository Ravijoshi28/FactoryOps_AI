package practice.services;

import java.time.Instant;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import practice.Dto.IncidentDetailResponse;
import practice.Dto.IncidentCreateRequest;
import practice.Dto.IncidentResponse;
import practice.Dto.IncidentStatusHistoryResponse;
import practice.Dto.IncidentStatusUpdateRequest;
import practice.Repository.IncidentRepository;
import practice.Repository.MachineRepository;
import practice.integration.IncidentCreatedEvent;
import practice.integration.IncidentEventPublisher;
import practice.entity.Incident;
import practice.entity.IncidentSeverity;
import practice.entity.IncidentStatus;
import practice.entity.IncidentStatusHistory;
import practice.entity.Machine;
import practice.entity.OrganizationRole;
import practice.security.CustomUserDetails;

@Service
public class IncidentService {
    private static final int MAX_PAGE_SIZE = 100;

    private final IncidentRepository incidents;
    private final MachineRepository machines;
    private final IncidentEventPublisher incidentEvents;

    public IncidentService(IncidentRepository incidents, MachineRepository machines, IncidentEventPublisher incidentEvents) {
        this.incidents = incidents;
        this.machines = machines;
        this.incidentEvents = incidentEvents;
    }

    @Transactional
    public IncidentResponse create(CustomUserDetails principal, IncidentCreateRequest request) {
        requireReporter(principal);
        Machine machine = machines.findByIdAndOrganizationId(request.machineId(), principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found"));
        Instant detectedAt = request.occurredAt() == null ? Instant.now() : request.occurredAt();
        if (detectedAt.isAfter(Instant.now().plus(Duration.ofMinutes(5)))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Incident time cannot be more than five minutes in the future");
        }
        Incident incident = new Incident();
        incident.setMachine(machine);
        incident.setReportedBy(principal.getUser());
        incident.setManualReport(true);
        incident.setTitle(request.title().trim());
        incident.setDescription(request.description().trim());
        incident.setSymptoms(request.symptoms().trim());
        incident.setSeverity(request.severity());
        incident.setStatus(IncidentStatus.OPEN);
        incident.setDetectedAt(detectedAt);
        incident.setObservedTemperature(request.observedTemperature());
        incident.setObservedVibration(request.observedVibration());
        incident.setObservedOperatingHours(request.observedOperatingHours());
        incident.setObservedNoiseLevel(request.observedNoiseLevel());
        IncidentStatusHistory initialHistory = new IncidentStatusHistory();
        initialHistory.setIncident(incident);
        initialHistory.setFromStatus(null);
        initialHistory.setToStatus(IncidentStatus.OPEN);
        initialHistory.setActorUserId(principal.getId());
        initialHistory.setChangedAt(Instant.now());
        incident.getStatusHistory().add(initialHistory);
        incident = incidents.save(incident);
        incidentEvents.publish(IncidentCreatedEvent.from(machine.getOrganization().getId(), machine.getId(),
                incident.getId(), incident.getSeverity(), incident.getDetectedAt(), request.observedTemperature(),
                request.observedVibration(), request.observedOperatingHours(), request.observedNoiseLevel()));
        return toResponse(incident);
    }

    @Transactional(readOnly = true)
    public Page<IncidentResponse> list(CustomUserDetails principal, Long machineId, IncidentStatus status,
                                       IncidentSeverity severity, Pageable pageable) {
        validatePageSize(pageable);
        return incidents.searchForOrganization(principal.getOrganizationId(), machineId, status, severity, pageable)
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public IncidentDetailResponse get(CustomUserDetails principal, Long incidentId) {
        Incident incident = findIncident(principal, incidentId);
        List<IncidentStatusHistoryResponse> history = incident.getStatusHistory().stream()
                .map(this::toHistoryResponse).toList();
        return new IncidentDetailResponse(toResponse(incident), history);
    }

    @Transactional
    public IncidentResponse updateStatus(CustomUserDetails principal, Long incidentId,
                                         IncidentStatusUpdateRequest request) {
        Incident incident = findIncident(principal, incidentId);
        requireIncidentUpdater(principal);
        IncidentStatus current = incident.getStatus();
        IncidentStatus target = request.status();
        if (current == target) return toResponse(incident);
        if (!allowedTransitions(current).contains(target)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Incident cannot transition from " + current + " to " + target);
        }
        if (isManagerOnlyTransition(target)) requireManager(principal);

        Instant now = Instant.now();
        incident.setStatus(target);
        if (target == IncidentStatus.RESOLVED || target == IncidentStatus.CLOSED) {
            if (incident.getResolvedAt() == null) incident.setResolvedAt(now);
        } else if (current == IncidentStatus.RESOLVED) {
            incident.setResolvedAt(null);
        }

        IncidentStatusHistory history = new IncidentStatusHistory();
        history.setIncident(incident);
        history.setFromStatus(current);
        history.setToStatus(target);
        history.setActorUserId(principal.getId());
        history.setChangedAt(now);
        incident.getStatusHistory().add(history);
        incidents.flush();
        return toResponse(incident);
    }

    private Incident findIncident(CustomUserDetails principal, Long incidentId) {
        return incidents.findByIdAndOrganizationId(incidentId, principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found"));
    }

    private void validatePageSize(Pageable pageable) {
        if (pageable.getPageSize() > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page size cannot exceed " + MAX_PAGE_SIZE);
        }
    }

    private Set<IncidentStatus> allowedTransitions(IncidentStatus current) {
        return switch (current) {
            case OPEN -> Set.of(IncidentStatus.INVESTIGATING, IncidentStatus.CLOSED);
            case INVESTIGATING -> Set.of(IncidentStatus.DIAGNOSED, IncidentStatus.RESOLVED, IncidentStatus.CLOSED);
            case DIAGNOSED -> Set.of(IncidentStatus.AWAITING_APPROVAL, IncidentStatus.RESOLVED, IncidentStatus.CLOSED);
            case AWAITING_APPROVAL -> Set.of(IncidentStatus.DIAGNOSED, IncidentStatus.IN_PROGRESS, IncidentStatus.CLOSED);
            case IN_PROGRESS -> Set.of(IncidentStatus.DIAGNOSED, IncidentStatus.RESOLVED);
            case RESOLVED -> Set.of(IncidentStatus.INVESTIGATING, IncidentStatus.CLOSED);
            case CLOSED -> Set.of();
        };
    }

    private boolean isManagerOnlyTransition(IncidentStatus target) {
        return target == IncidentStatus.AWAITING_APPROVAL || target == IncidentStatus.IN_PROGRESS
                || target == IncidentStatus.CLOSED;
    }

    private void requireIncidentUpdater(CustomUserDetails principal) {
        if (principal.getRole().equals(OrganizationRole.OPERATOR.name())) {
            throw new AccessDeniedException("Operators cannot change incident status");
        }
    }

    private void requireReporter(CustomUserDetails principal) {
        String role = principal.getRole();
        if (!role.equals(OrganizationRole.OWNER.name()) && !role.equals(OrganizationRole.ADMIN.name())
                && !role.equals(OrganizationRole.MANAGER.name()) && !role.equals(OrganizationRole.OPERATOR.name())) {
            throw new AccessDeniedException("This role cannot report incidents");
        }
    }

    private void requireManager(CustomUserDetails principal) {
        String role = principal.getRole();
        if (!role.equals(OrganizationRole.OWNER.name()) && !role.equals(OrganizationRole.ADMIN.name())
                && !role.equals(OrganizationRole.MANAGER.name())) {
            throw new AccessDeniedException("Only organization owners, admins, and managers can approve or close incidents");
        }
    }

    private IncidentResponse toResponse(Incident incident) {
        return new IncidentResponse(incident.getId(), incident.getMachine().getId(), incident.getMachine().getName(),
                incident.getMachine().getMachineCode(), incident.getTitle(), incident.getDescription(),
                incident.getSymptoms(), incident.getReportedBy() == null ? null : incident.getReportedBy().getName(),
                incident.isManualReport(), incident.getObservedTemperature(), incident.getObservedVibration(),
                incident.getObservedOperatingHours(), incident.getObservedNoiseLevel(), incident.getSeverity(),
                incident.getStatus(), incident.getDiagnosisStatus(), incident.getDetectedAt(), incident.getResolvedAt(),
                incident.getCreatedAt(), incident.getUpdatedAt());
    }

    private IncidentStatusHistoryResponse toHistoryResponse(IncidentStatusHistory history) {
        return new IncidentStatusHistoryResponse(history.getFromStatus(), history.getToStatus(),
                history.getActorUserId(), history.getChangedAt());
    }
}

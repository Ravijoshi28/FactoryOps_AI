package practice.services;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import practice.Dto.TechnicianAvailabilityUpdateRequest;
import practice.Dto.TechnicianCreateRequest;
import practice.Dto.TechnicianResponse;
import practice.Dto.TechnicianUpdateRequest;
import practice.Repository.TechnicianRepository;
import practice.Repository.UserRepository;
import practice.Repository.WorkOrderRepository;
import practice.entity.OrganizationRole;
import practice.entity.Technician;
import practice.entity.TechnicianAvailability;
import practice.entity.User;
import practice.entity.WorkOrderStatus;
import practice.security.CustomUserDetails;

@Service
public class TechnicianService {
    private static final int MAX_PAGE_SIZE = 100;

    private final TechnicianRepository technicians;
    private final UserRepository users;
    private final WorkOrderRepository workOrders;

    public TechnicianService(TechnicianRepository technicians, UserRepository users, WorkOrderRepository workOrders) {
        this.technicians = technicians;
        this.users = users;
        this.workOrders = workOrders;
    }

    @Transactional
    public TechnicianResponse create(CustomUserDetails principal, TechnicianCreateRequest request) {
        requireManager(principal);
        User user = users.findByIdAndOrganizationId(request.employeeUserId(), principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Employee not found"));
        if (user.getRole() != OrganizationRole.TECHNICIAN) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The selected employee does not have the TECHNICIAN role");
        }
        Technician technician = technicians.findByUserIdAndOrganizationId(user.getId(), principal.getOrganizationId())
                .orElseGet(Technician::new);
        technician.setUser(user);
        technician.setOrganization(user.getOrganization());
        technician.setSkills(normalizeSkills(request.skills()));
        technician.setAvailability(request.availability() == null ? TechnicianAvailability.AVAILABLE : request.availability());
        return toResponse(technicians.save(technician));
    }

    @Transactional(readOnly = true)
    public Page<TechnicianResponse> list(CustomUserDetails principal, TechnicianAvailability availability,
                                         String skill, Pageable pageable) {
        validatePageSize(pageable);
        String normalizedSkill = skill == null || skill.isBlank() ? null : skill.trim();
        return technicians.search(principal.getOrganizationId(), availability, normalizedSkill, pageable)
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public TechnicianResponse get(CustomUserDetails principal, Long technicianId) {
        return toResponse(findTechnician(principal, technicianId));
    }

    @Transactional
    public TechnicianResponse update(CustomUserDetails principal, Long technicianId, TechnicianUpdateRequest request) {
        requireManager(principal);
        Technician technician = technicians.findByIdAndOrganizationIdForUpdate(technicianId, principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Technician not found"));
        rejectAvailabilityOverrideWithActiveOrder(technician, request.availability());
        technician.setSkills(normalizeSkills(request.skills()));
        technician.setAvailability(request.availability());
        return toResponse(technician);
    }

    @Transactional
    public TechnicianResponse updateAvailability(CustomUserDetails principal, Long technicianId,
                                                  TechnicianAvailabilityUpdateRequest request) {
        Technician technician = technicians.findByIdAndOrganizationIdForUpdate(technicianId, principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Technician not found"));
        if (!technician.getUser().getId().equals(principal.getId())) requireManager(principal);
        rejectAvailabilityOverrideWithActiveOrder(technician, request.availability());
        technician.setAvailability(request.availability());
        return toResponse(technician);
    }

    private Technician findTechnician(CustomUserDetails principal, Long technicianId) {
        return technicians.findByIdAndOrganizationId(technicianId, principal.getOrganizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Technician not found"));
    }

    private Set<String> normalizeSkills(List<String> skills) {
        Set<String> normalized = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String skill : skills) {
            if (skill != null && !skill.isBlank()) normalized.add(skill.trim());
        }
        return normalized;
    }

    private void rejectAvailabilityOverrideWithActiveOrder(Technician technician, TechnicianAvailability availability) {
        boolean activeWorkOrder = workOrders.existsByAssignedTechnicianIdAndStatusIn(technician.getId(), List.of(
                WorkOrderStatus.ASSIGNED, WorkOrderStatus.IN_PROGRESS));
        if (activeWorkOrder && availability != TechnicianAvailability.BUSY) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Availability cannot change while the technician has an active assigned work order");
        }
    }

    private void requireManager(CustomUserDetails principal) {
        String role = principal.getRole();
        if (!role.equals(OrganizationRole.OWNER.name()) && !role.equals(OrganizationRole.ADMIN.name())
                && !role.equals(OrganizationRole.MANAGER.name())) {
            throw new AccessDeniedException("Only organization owners, admins, and managers can manage technician profiles");
        }
    }

    private void validatePageSize(Pageable pageable) {
        if (pageable.getPageSize() > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page size cannot exceed " + MAX_PAGE_SIZE);
        }
    }

    private TechnicianResponse toResponse(Technician technician) {
        User user = technician.getUser();
        return new TechnicianResponse(technician.getId(), user.getId(), user.getName(), user.getEmail(),
                technician.getSkills().stream().sorted(String.CASE_INSENSITIVE_ORDER).toList(),
                technician.getAvailability());
    }
}

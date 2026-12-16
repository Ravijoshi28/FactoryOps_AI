package practice.services;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import practice.Dto.EmployeeResponse;
import practice.Dto.EmployeeCreateRequest;
import practice.Dto.OrganizationRegistrationRequest;
import practice.Dto.OrganizationResponse;
import practice.Dto.OrganizationUpdateRequest;
import practice.Repository.OrganizationRepository;
import practice.Repository.TechnicianRepository;
import practice.Repository.UserRepository;
import practice.entity.Organization;
import practice.entity.OrganizationRole;
import practice.entity.Technician;
import practice.entity.TechnicianAvailability;
import practice.entity.User;
import practice.security.CustomUserDetails;

@Service
public class OrganizationService {
    private final OrganizationRepository organizations;
    private final UserRepository users;
    private final TechnicianRepository technicians;
    private final PasswordEncoder passwordEncoder;

    public OrganizationService(OrganizationRepository organizations, UserRepository users,
                               TechnicianRepository technicians, PasswordEncoder passwordEncoder) {
        this.organizations = organizations;
        this.users = users;
        this.technicians = technicians;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public OrganizationResponse register(OrganizationRegistrationRequest request) {
        if (users.existsByEmailIgnoreCase(request.ownerEmail().trim())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists");
        }
        Organization organization = new Organization();
        organization.setName(request.organizationName().trim());
        organization.setIndustry(request.industry());
        organization.setAddress(request.address());
        organization = organizations.save(organization);

        User owner = new User();
        owner.setName(request.ownerName().trim());
        owner.setEmail(request.ownerEmail().trim().toLowerCase());
        owner.setPassword(passwordEncoder.encode(request.ownerPassword()));
        owner.setRole(OrganizationRole.OWNER);
        owner.setOrganization(organization);
        users.save(owner);
        return toResponse(organization);
    }

    @Transactional(readOnly = true)
    public OrganizationResponse getMyOrganization(CustomUserDetails principal) {
        return toResponse(findOrganization(principal.getOrganizationId()));
    }

    @Transactional
    public OrganizationResponse updateMyOrganization(CustomUserDetails principal, OrganizationUpdateRequest request) {
        requireManagement(principal);
        Organization organization = findOrganization(principal.getOrganizationId());
        organization.setName(request.name().trim());
        organization.setIndustry(request.industry());
        organization.setAddress(request.address());
        organizations.flush();
        return toResponse(organization);
    }

    @Transactional(readOnly = true)
    public List<EmployeeResponse> employees(CustomUserDetails principal) {
        return users.findAllByOrganizationIdOrderByNameAsc(principal.getOrganizationId()).stream()
                .map(user -> new EmployeeResponse(user.getId(), user.getName(), user.getEmail(), user.getRole(), user.isEnabled()))
                .toList();
    }

    @Transactional
    public EmployeeResponse addEmployee(CustomUserDetails principal, EmployeeCreateRequest request) {
        requireManagement(principal);
        if (request.role() == OrganizationRole.OWNER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An organization can only have its registering owner created during registration");
        }
        if (users.existsByEmailIgnoreCase(request.email().trim())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists");
        }
        User employee = new User();
        employee.setName(request.name().trim());
        employee.setEmail(request.email().trim().toLowerCase());
        employee.setPassword(passwordEncoder.encode(request.password()));
        employee.setRole(request.role());
        employee.setOrganization(findOrganization(principal.getOrganizationId()));
        employee = users.save(employee);
        if (employee.getRole() == OrganizationRole.TECHNICIAN) {
            Technician technician = new Technician();
            technician.setUser(employee);
            technician.setOrganization(employee.getOrganization());
            technician.setAvailability(TechnicianAvailability.AVAILABLE);
            technicians.save(technician);
        }
        return new EmployeeResponse(employee.getId(), employee.getName(), employee.getEmail(), employee.getRole(), employee.isEnabled());
    }

    private Organization findOrganization(Long id) {
        return organizations.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Organization not found"));
    }

    private void requireManagement(CustomUserDetails principal) {
        if (!OrganizationRole.OWNER.name().equals(principal.getRole())
                && !OrganizationRole.ADMIN.name().equals(principal.getRole())) {
            throw new AccessDeniedException("Only organization owners and admins can update organization details");
        }
    }

    private OrganizationResponse toResponse(Organization organization) {
        return new OrganizationResponse(organization.getId(), organization.getName(), organization.getIndustry(),
                organization.getAddress(), organization.getCreatedAt(), organization.getUpdatedAt());
    }
}

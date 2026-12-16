package practice.controller;

import java.util.List;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import practice.Dto.EmployeeResponse;
import practice.Dto.EmployeeCreateRequest;
import practice.Dto.OrganizationRegistrationRequest;
import practice.Dto.OrganizationResponse;
import practice.Dto.OrganizationUpdateRequest;
import practice.security.CustomUserDetails;
import practice.services.OrganizationService;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;

@RestController
@RequestMapping("/api/v1/organizations")
public class OrganizationController {
    private final OrganizationService service;

    public OrganizationController(OrganizationService service) { this.service = service; }

    @PostMapping("/register")
    @SecurityRequirements
    @ResponseStatus(HttpStatus.CREATED)
    public OrganizationResponse register(@Valid @RequestBody OrganizationRegistrationRequest request) {
        return service.register(request);
    }

    @GetMapping("/me")
    public OrganizationResponse getMyOrganization(@AuthenticationPrincipal CustomUserDetails principal) {
        return service.getMyOrganization(principal);
    }

    @PatchMapping("/me")
    public OrganizationResponse updateMyOrganization(@AuthenticationPrincipal CustomUserDetails principal,
                                                     @Valid @RequestBody OrganizationUpdateRequest request) {
        return service.updateMyOrganization(principal, request);
    }

    @GetMapping("/me/employees")
    public List<EmployeeResponse> employees(@AuthenticationPrincipal CustomUserDetails principal) {
        return service.employees(principal);
    }

    @PostMapping("/me/employees")
    @ResponseStatus(HttpStatus.CREATED)
    public EmployeeResponse addEmployee(@AuthenticationPrincipal CustomUserDetails principal,
                                        @Valid @RequestBody EmployeeCreateRequest request) {
        return service.addEmployee(principal, request);
    }
}

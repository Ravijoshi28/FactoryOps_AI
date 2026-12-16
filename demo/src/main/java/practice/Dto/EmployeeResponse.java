package practice.Dto;

import practice.entity.OrganizationRole;

public record EmployeeResponse(Long id, String name, String email, OrganizationRole role, boolean enabled) { }

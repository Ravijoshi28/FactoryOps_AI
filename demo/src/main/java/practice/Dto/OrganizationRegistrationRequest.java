package practice.Dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record OrganizationRegistrationRequest(
        @NotBlank @Size(max = 150) String organizationName,
        @Size(max = 120) String industry,
        @Size(max = 500) String address,
        @NotBlank @Size(max = 120) String ownerName,
        @NotBlank @Email @Size(max = 254) String ownerEmail,
        @NotBlank @Size(min = 12, max = 72) String ownerPassword) { }

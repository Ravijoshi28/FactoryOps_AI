package practice.Dto;

import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import practice.entity.TechnicianAvailability;

public record TechnicianUpdateRequest(
        @NotNull @Size(max = 50) List<@NotNull @NotBlank @Size(max = 80) String> skills,
        @NotNull TechnicianAvailability availability) { }

package practice.Dto;

import jakarta.validation.constraints.NotNull;
import practice.entity.TechnicianAvailability;

public record TechnicianAvailabilityUpdateRequest(@NotNull TechnicianAvailability availability) { }

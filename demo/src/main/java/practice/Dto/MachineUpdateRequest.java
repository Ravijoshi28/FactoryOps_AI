package practice.Dto;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import practice.entity.MachineStatus;

public record MachineUpdateRequest(
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Size(max = 80) String machineCode,
        @NotBlank @Size(max = 100) String machineType,
        @Size(max = 120) String manufacturer,
        @Size(max = 120) String modelNumber,
        LocalDate installationDate,
        @NotNull MachineStatus status) { }

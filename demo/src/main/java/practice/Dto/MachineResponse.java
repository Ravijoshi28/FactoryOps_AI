package practice.Dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import practice.entity.MachineStatus;

public record MachineResponse(Long id, String name, String machineCode, String machineType,
                              String manufacturer, String modelNumber, LocalDate installationDate,
                              MachineStatus status, List<MachineOperatingLimitResponse> operatingLimits,
                              LocalDateTime createdAt, LocalDateTime updatedAt) { }

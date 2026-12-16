package practice.Dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DiagnosisFailureRequest(@NotBlank @Size(max = 80) String failureCode) { }

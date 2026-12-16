package practice.Dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;

public record MachineOperatingLimitRequest(
        @NotBlank @Pattern(regexp = "[A-Za-z][A-Za-z0-9_.-]{0,79}") String parameterKey,
        @Digits(integer = 12, fraction = 4) BigDecimal minimumValue,
        @Digits(integer = 12, fraction = 4) BigDecimal maximumValue,
        @Size(max = 24) String unit) { }

package practice.Dto;

import java.math.BigDecimal;

public record MachineOperatingLimitResponse(String parameterKey, BigDecimal minimumValue,
                                            BigDecimal maximumValue, String unit) { }

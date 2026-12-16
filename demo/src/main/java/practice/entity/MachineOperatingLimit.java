package practice.entity;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "machine_operating_limits",
       uniqueConstraints = @UniqueConstraint(name = "uk_machine_limit_key", columnNames = {"machine_id", "parameter_key"}),
       indexes = @Index(name = "idx_machine_limits_machine", columnList = "machine_id"))
@Getter
@Setter
@NoArgsConstructor
public class MachineOperatingLimit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Size(max = 80)
    @Column(name = "parameter_key", nullable = false, length = 80)
    private String parameterKey;

    @Column(name = "minimum_value", precision = 16, scale = 4)
    private BigDecimal minimumValue;

    @Column(name = "maximum_value", precision = 16, scale = 4)
    private BigDecimal maximumValue;

    @Size(max = 24)
    @Column(length = 24)
    private String unit;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "machine_id", nullable = false)
    private Machine machine;
}

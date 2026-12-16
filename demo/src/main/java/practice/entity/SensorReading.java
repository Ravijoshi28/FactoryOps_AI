package practice.entity;

import java.math.BigDecimal;
import java.time.Instant;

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
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "sensor_readings", indexes =
        @Index(name = "idx_sensor_reading_machine_time", columnList = "machine_id, recorded_at"),
        uniqueConstraints = @UniqueConstraint(name = "uk_sensor_reading_machine_time", columnNames = {"machine_id", "recorded_at"}))
@Getter
@Setter
@NoArgsConstructor
public class SensorReading {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "machine_id", nullable = false, updatable = false)
    private Machine machine;

    @Column(nullable = false, precision = 14, scale = 4)
    private BigDecimal temperature;

    @Column(nullable = false, precision = 14, scale = 4)
    private BigDecimal vibration;

    @Column(name = "operating_hours", nullable = false, precision = 14, scale = 4)
    private BigDecimal operatingHours;

    @Column(name = "noise_level", precision = 14, scale = 4)
    private BigDecimal noiseLevel;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;
}

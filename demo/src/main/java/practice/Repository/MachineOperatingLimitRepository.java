package practice.Repository;

import org.springframework.data.jpa.repository.JpaRepository;
import practice.entity.MachineOperatingLimit;

public interface MachineOperatingLimitRepository extends JpaRepository<MachineOperatingLimit, Long> { }

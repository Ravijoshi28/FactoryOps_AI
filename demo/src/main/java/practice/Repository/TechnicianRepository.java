package practice.Repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import practice.entity.Technician;
import practice.entity.TechnicianAvailability;

public interface TechnicianRepository extends JpaRepository<Technician, Long> {
    Optional<Technician> findByIdAndOrganizationId(Long id, Long organizationId);
    Optional<Technician> findByUserIdAndOrganizationId(Long userId, Long organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Technician t where t.id = :technicianId and t.organization.id = :organizationId")
    Optional<Technician> findByIdAndOrganizationIdForUpdate(@Param("technicianId") Long technicianId,
                                                            @Param("organizationId") Long organizationId);

   @Query("""
    select distinct t
    from Technician t
    where t.organization.id = :organizationId
    and (:availability is null or t.availability = :availability)
    and (
        cast(:skill as string) is null
        or exists (
            select s
            from Technician t2
            join t2.skills s
            where t2 = t
            and lower(s) = lower(cast(:skill as string))
        )
    )
""")
Page<Technician> search(
        @Param("organizationId") Long organizationId,
        @Param("availability") TechnicianAvailability availability,
        @Param("skill") String skill,
        Pageable pageable
);
}

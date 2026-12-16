package practice.Repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import practice.entity.InventoryItem;

public interface InventoryItemRepository extends JpaRepository<InventoryItem, Long> {
    Page<InventoryItem> findAllByOrganizationId(Long organizationId, Pageable pageable);
    Page<InventoryItem> findAllByOrganizationIdAndAvailableQuantityGreaterThan(Long organizationId, int quantity, Pageable pageable);
    Optional<InventoryItem> findByIdAndOrganizationId(Long id, Long organizationId);
    boolean existsByOrganizationIdAndPartNumber(Long organizationId, String partNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InventoryItem i where i.id = :itemId and i.organization.id = :organizationId")
    Optional<InventoryItem> findByIdAndOrganizationIdForUpdate(@Param("itemId") Long itemId,
                                                               @Param("organizationId") Long organizationId);
}

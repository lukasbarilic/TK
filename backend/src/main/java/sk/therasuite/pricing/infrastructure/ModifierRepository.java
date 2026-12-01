package sk.therasuite.pricing.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ModifierRepository extends JpaRepository<OccupancyModifier, Long> {

  List<OccupancyModifier> findByPriceListIdOrderById(Long priceListId);
}

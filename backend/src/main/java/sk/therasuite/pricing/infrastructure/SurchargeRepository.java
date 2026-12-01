package sk.therasuite.pricing.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SurchargeRepository extends JpaRepository<PriceSurcharge, Long> {

  List<PriceSurcharge> findByPriceListIdOrderById(Long priceListId);
}

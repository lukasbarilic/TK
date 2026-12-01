package sk.therasuite.pricing.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiscountRepository extends JpaRepository<PriceDiscount, Long> {

  List<PriceDiscount> findByPriceListIdOrderById(Long priceListId);
}

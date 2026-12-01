package sk.therasuite.pricing.infrastructure;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiscountTargetRepository extends JpaRepository<PriceDiscountTarget, Long> {

  List<PriceDiscountTarget> findByPriceDiscountIdInOrderById(Collection<Long> discountIds);
}

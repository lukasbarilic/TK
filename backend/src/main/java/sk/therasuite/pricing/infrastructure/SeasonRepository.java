package sk.therasuite.pricing.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SeasonRepository extends JpaRepository<PriceSeason, Long> {

  List<PriceSeason> findByPriceListIdOrderByDateFromAscIdAsc(Long priceListId);
}

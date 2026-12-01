package sk.therasuite.pricing.infrastructure;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RateRepository extends JpaRepository<PriceRate, Long> {

  List<PriceRate> findByPriceSeasonIdInOrderById(Collection<Long> seasonIds);
}

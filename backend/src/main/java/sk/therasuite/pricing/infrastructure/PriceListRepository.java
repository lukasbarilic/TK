package sk.therasuite.pricing.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PriceListRepository extends JpaRepository<PriceList, Long> {

  List<PriceList> findAllByOrderByValidFromDescIdDesc();

  List<PriceList> findByStatus(String status);
}

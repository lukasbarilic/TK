package sk.therasuite.catalog.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BaseCategoryRepository extends JpaRepository<BaseCategory, Long> {

  List<BaseCategory> findByActiveTrueOrderByIdAsc();
}

package sk.therasuite.businessday.application;

import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;
import sk.therasuite.businessday.domain.ClosingRule;
import sk.therasuite.businessday.domain.Finding;
import sk.therasuite.businessday.infrastructure.BusinessDayQueries;

/** Karty s neaktuálnou cenou (chýbajúca sadzba po zmene pobytu); zistenie len na vedomie. */
@Component
public class PriceStaleRule implements ClosingRule {

  public static final String CODE = "PRICE_STALE";

  private final BusinessDayQueries queries;

  public PriceStaleRule(BusinessDayQueries queries) {
    this.queries = queries;
  }

  @Override
  public String code() {
    return CODE;
  }

  @Override
  public List<Finding> evaluate(long receptionId, LocalDate businessDate) {
    return queries.cardsWithStalePrice().stream()
        .map(c -> new Finding(CODE, c.id(), "Karta " + c.number() + " má neaktuálnu cenu."))
        .toList();
  }
}

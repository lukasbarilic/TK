package sk.therasuite.pricing.domain;

/** Chybové kódy výpočtu ceny (docs/HLD-cenotvorba.md kap. 5). */
public enum PricingError {
  /** Pre kategóriu, sezónu a obsadenosť nie je v cenníku sadzba. */
  NO_RATE,
  /** Pre dátum noci nie je platný cenník. */
  NO_PRICE_LIST,
  /** Balík nemožno založiť na kratší pobyt, než vyžaduje. */
  PACKAGE_TOO_SHORT,
  /** Prvá osoba v izbe (karta) musí byť dospelá. */
  NO_ADULT_GUEST,
  /** Rozpis služieb balíka je vyšší než cena balíka (neplatný cenník). */
  INVALID_PACKAGE_BREAKDOWN
}

package sk.therasuite.pricing.domain;

/** Chyba výpočtu ceny s kódom pre jednotný chybový formát. */
public class PricingException extends RuntimeException {

  private final PricingError code;

  public PricingException(PricingError code, String message) {
    super(code + ": " + message);
    this.code = code;
  }

  public PricingError code() {
    return code;
  }
}

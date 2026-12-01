package sk.therasuite.pricing.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sk.therasuite.iam.application.PermissionChecker;
import sk.therasuite.iam.domain.Permissions;
import sk.therasuite.pricing.infrastructure.PriceInputQueries;
import sk.therasuite.pricing.infrastructure.PriceInputQueries.CardRow;
import sk.therasuite.pricing.infrastructure.ReservationPrice;
import sk.therasuite.pricing.infrastructure.ReservationPriceLine;
import sk.therasuite.pricing.infrastructure.ReservationPriceLineRepository;
import sk.therasuite.pricing.infrastructure.ReservationPriceRepository;
import sk.therasuite.shared.AuditedOperation;
import sk.therasuite.shared.application.ApiException;

/**
 * Ručná zľava alebo príplatok (docs/HLD-cenotvorba.md kap. 7): povinný dôvod, percento zľavy
 * obmedzené limitom oprávnenia {@code PRICE_OVERRIDE} danej roly. Prepočet ručné riadky zachová.
 */
@Service
public class ManualPriceLineService {

  public enum Type {
    DISCOUNT,
    SURCHARGE
  }

  /**
   * Zľava: práve jedno z {@code percent} (zo súčtu platenom klientom bez ručných riadkov) alebo
   * {@code amount}; príplatok: len {@code amount}.
   */
  public record ManualLineCommand(
      @NotNull Type type,
      BigDecimal percent,
      BigDecimal amount,
      @NotBlank @Size(max = 500) String note) {}

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

  private final ReservationPriceRepository prices;
  private final ReservationPriceLineRepository lines;
  private final PriceInputQueries inputs;
  private final PermissionChecker permissions;

  public ManualPriceLineService(
      ReservationPriceRepository prices,
      ReservationPriceLineRepository lines,
      PriceInputQueries inputs,
      PermissionChecker permissions) {
    this.prices = prices;
    this.lines = lines;
    this.inputs = inputs;
    this.permissions = permissions;
  }

  @AuditedOperation(operation = "PRICE_MANUAL_LINE_ADD")
  @Transactional
  public PriceView add(long reservationId, ManualLineCommand cmd) {
    int limit = permissions.limit(Permissions.PRICE_OVERRIDE);
    CardRow card = requireCard(reservationId);
    ReservationPrice price = requirePrice(reservationId);
    requireUnlocked(price);
    if (cmd.note() == null || cmd.note().isBlank()) {
      throw invalid("Dôvod ručného riadku je povinný.");
    }
    List<ReservationPriceLine> all = lines.findByReservationPriceIdOrderById(price.getId());
    BigDecimal amount =
        cmd.type() == Type.DISCOUNT ? discount(cmd, all, price, limit) : surcharge(cmd);
    lines.saveAndFlush(
        ReservationPriceLine.manual(
            price.getId(),
            card.arrivalDate(),
            card.departureDate(),
            amount,
            "MANUAL_" + cmd.type().name(),
            cmd.note().strip()));
    price.setTotals(
        price.getTotal().add(amount), price.getTotalClient().add(amount), price.getTotalPayer());
    prices.saveAndFlush(price);
    return PriceView.of(price, lines.findByReservationPriceIdOrderById(price.getId()));
  }

  @AuditedOperation(operation = "PRICE_MANUAL_LINE_DELETE")
  @Transactional
  public PriceView delete(long reservationId, long lineId) {
    permissions.require(Permissions.PRICE_OVERRIDE);
    requireCard(reservationId);
    ReservationPrice price = requirePrice(reservationId);
    requireUnlocked(price);
    ReservationPriceLine line =
        lines.findById(lineId)
            .filter(l -> java.util.Objects.equals(l.getReservationPriceId(), price.getId()))
            .filter(l -> "MANUAL".equals(l.getKind()))
            .orElseThrow(
                () ->
                    new ApiException(
                        HttpStatus.NOT_FOUND, "NOT_FOUND", "Ručný riadok neexistuje."));
    lines.delete(line);
    lines.flush();
    BigDecimal amount = line.getAmount();
    price.setTotals(
        price.getTotal().subtract(amount),
        price.getTotalClient().subtract(amount),
        price.getTotalPayer());
    prices.saveAndFlush(price);
    return PriceView.of(price, lines.findByReservationPriceIdOrderById(price.getId()));
  }

  /** Záporná suma zľavy; celková ručná zľava nepresiahne limit roly v % základu. */
  private BigDecimal discount(
      ManualLineCommand cmd, List<ReservationPriceLine> all, ReservationPrice price, int limit) {
    if ((cmd.percent() == null) == (cmd.amount() == null)) {
      throw invalid("Zadajte práve jedno z polí percent a amount.");
    }
    BigDecimal manualTotal = manualTotal(all);
    BigDecimal base = price.getTotalClient().subtract(manualTotal);
    if (base.signum() <= 0) {
      throw invalid("Karta nemá sumu, z ktorej by sa dala poskytnúť zľava.");
    }
    BigDecimal discount;
    if (cmd.percent() != null) {
      if (cmd.percent().signum() <= 0 || cmd.percent().compareTo(HUNDRED) > 0) {
        throw invalid("Percento zľavy musí byť väčšie ako 0 a najviac 100.");
      }
      discount = base.multiply(cmd.percent()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    } else {
      if (cmd.amount().signum() <= 0) {
        throw invalid("Suma zľavy musí byť kladná.");
      }
      discount = cmd.amount().setScale(2, RoundingMode.HALF_UP);
    }
    BigDecimal alreadyGiven =
        all.stream()
            .filter(l -> "MANUAL".equals(l.getKind()) && l.getAmount().signum() < 0)
            .map(l -> l.getAmount().negate())
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    BigDecimal totalDiscount = alreadyGiven.add(discount);
    if (totalDiscount.compareTo(base) > 0) {
      throw invalid("Zľava je vyššia ako suma, ktorú platí klient.");
    }
    BigDecimal percentOfBase =
        totalDiscount.multiply(HUNDRED).divide(base, 4, RoundingMode.HALF_UP);
    if (percentOfBase.compareTo(BigDecimal.valueOf(limit)) > 0) {
      throw new ApiException(
          HttpStatus.FORBIDDEN,
          "DISCOUNT_LIMIT_EXCEEDED",
          "Ručná zľava presahuje váš limit " + limit + " %.");
    }
    return discount.negate();
  }

  private static BigDecimal surcharge(ManualLineCommand cmd) {
    if (cmd.percent() != null || cmd.amount() == null || cmd.amount().signum() <= 0) {
      throw invalid("Príplatok vyžaduje kladnú sumu (amount).");
    }
    return cmd.amount().setScale(2, RoundingMode.HALF_UP);
  }

  private static BigDecimal manualTotal(List<ReservationPriceLine> all) {
    return all.stream()
        .filter(l -> "MANUAL".equals(l.getKind()))
        .map(ReservationPriceLine::getAmount)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  private CardRow requireCard(long reservationId) {
    CardRow card = inputs.card(reservationId);
    if (card == null) {
      throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Karta neexistuje.");
    }
    return card;
  }

  private ReservationPrice requirePrice(long reservationId) {
    return prices
        .findByReservationId(reservationId)
        .orElseThrow(
            () ->
                new ApiException(
                    HttpStatus.NOT_FOUND, "NOT_FOUND", "Karta nemá kalkuláciu ceny."));
  }

  private void requireUnlocked(ReservationPrice price) {
    if (price.isLocked()) {
      throw new ApiException(
          HttpStatus.CONFLICT, "PRICE_LOCKED", "Cena karty je zamknutá. Najprv ju odomknite.");
    }
  }

  private static ApiException invalid(String message) {
    return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", message);
  }
}

package sk.therasuite.pricing.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import sk.therasuite.pricing.application.GuestCoverageService;
import sk.therasuite.pricing.application.GuestCoverageService.CoverageCommand;
import sk.therasuite.pricing.application.GuestCoverageService.CoverageView;
import sk.therasuite.pricing.application.ManualPriceLineService;
import sk.therasuite.pricing.application.ManualPriceLineService.ManualLineCommand;
import sk.therasuite.pricing.application.PriceQuoteService;
import sk.therasuite.pricing.application.PriceQuoteService.QuoteCommand;
import sk.therasuite.pricing.application.PriceView;
import sk.therasuite.pricing.application.ReservationPackageService;
import sk.therasuite.pricing.application.ReservationPackageService.PackageView;
import sk.therasuite.pricing.application.ReservationPackageService.PackagesCommand;
import sk.therasuite.pricing.application.ReservationPriceService;
import sk.therasuite.pricing.application.ReservationPriceService.WhatIf;
import sk.therasuite.pricing.domain.PriceRequest;

/**
 * REST API ceny karty, krytia hosťa, balíkov karty a ponuky (docs/HLD-cenotvorba.md kap. 8).
 * Oprávnenia kontrolujú služby.
 */
@RestController
@RequestMapping("/api")
public class PriceController {

  /** Balík pre náhľad „čo ak“. */
  public record PreviewPackage(
      Long guestId, @NotNull Long packageId, @NotNull LocalDate dateFrom, @NotNull LocalDate dateTo) {}

  /** Zmenené vstupy náhľadu; vynechané pole znamená hodnotu z karty. */
  public record PreviewRequest(
      String promoCode, List<@Valid PreviewPackage> packages, Boolean currentPriceLists) {}

  private final ReservationPriceService prices;
  private final ManualPriceLineService manualLines;
  private final GuestCoverageService coverages;
  private final ReservationPackageService packages;
  private final PriceQuoteService quotes;

  public PriceController(
      ReservationPriceService prices,
      ManualPriceLineService manualLines,
      GuestCoverageService coverages,
      ReservationPackageService packages,
      PriceQuoteService quotes) {
    this.prices = prices;
    this.manualLines = manualLines;
    this.coverages = coverages;
    this.packages = packages;
    this.quotes = quotes;
  }

  @GetMapping("/reservations/{id}/price")
  public PriceView get(@PathVariable long id) {
    return prices.view(id);
  }

  @PostMapping("/reservations/{id}/price/preview")
  public PriceView.Comparison preview(
      @PathVariable long id, @Valid @RequestBody(required = false) PreviewRequest body) {
    if (body == null) {
      return prices.preview(id, new WhatIf(null, null, false));
    }
    List<PriceRequest.PackageAssignment> assignments =
        body.packages() == null
            ? null
            : body.packages().stream()
                .map(
                    p ->
                        new PriceRequest.PackageAssignment(
                            p.guestId(), p.packageId(), p.dateFrom(), p.dateTo()))
                .toList();
    return prices.preview(
        id, new WhatIf(body.promoCode(), assignments, Boolean.TRUE.equals(body.currentPriceLists())));
  }

  @PostMapping("/reservations/{id}/price/recalculate")
  public PriceView recalculate(@PathVariable long id) {
    return prices.recalculateOnRequest(id);
  }

  @PostMapping("/reservations/{id}/price/reprice")
  public PriceView.Comparison reprice(@PathVariable long id) {
    return prices.reprice(id);
  }

  @PostMapping("/reservations/{id}/price/lock")
  public PriceView lock(@PathVariable long id) {
    return prices.lock(id);
  }

  @PostMapping("/reservations/{id}/price/unlock")
  public PriceView unlock(@PathVariable long id) {
    return prices.unlock(id);
  }

  @PostMapping("/reservations/{id}/price/manual-lines")
  @ResponseStatus(HttpStatus.CREATED)
  public PriceView addManualLine(@PathVariable long id, @Valid @RequestBody ManualLineCommand body) {
    return manualLines.add(id, body);
  }

  @DeleteMapping("/reservations/{id}/price/manual-lines/{lineId}")
  public PriceView deleteManualLine(@PathVariable long id, @PathVariable long lineId) {
    return manualLines.delete(id, lineId);
  }

  @GetMapping("/reservations/{id}/guests/{guestId}/coverage")
  public CoverageView getCoverage(@PathVariable long id, @PathVariable long guestId) {
    return coverages.get(id, guestId).value();
  }

  @PutMapping("/reservations/{id}/guests/{guestId}/coverage")
  public CoverageView putCoverage(
      @PathVariable long id, @PathVariable long guestId, @Valid @RequestBody CoverageCommand body) {
    return coverages.put(id, guestId, body);
  }

  @DeleteMapping("/reservations/{id}/guests/{guestId}/coverage")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteCoverage(@PathVariable long id, @PathVariable long guestId) {
    coverages.delete(id, guestId);
  }

  @GetMapping("/reservations/{id}/packages")
  public List<PackageView> getPackages(@PathVariable long id) {
    return packages.list(id);
  }

  @PutMapping("/reservations/{id}/packages")
  public List<PackageView> putPackages(
      @PathVariable long id, @Valid @RequestBody PackagesCommand body) {
    return packages.replace(id, body);
  }

  @PostMapping("/pricing/quote")
  public PriceView quote(@Valid @RequestBody QuoteCommand body) {
    return quotes.quote(body);
  }
}

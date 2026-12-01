package sk.therasuite.pricing.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import sk.therasuite.pricing.application.AgeGroupService;
import sk.therasuite.pricing.application.AgeGroupService.AgeGroupCommand;
import sk.therasuite.pricing.application.AgeGroupService.AgeGroupView;
import sk.therasuite.pricing.application.PackageAdminService;
import sk.therasuite.pricing.application.PackageAdminService.CreatePackageCommand;
import sk.therasuite.pricing.application.PackageAdminService.ItemCommand;
import sk.therasuite.pricing.application.PackageAdminService.ItemView;
import sk.therasuite.pricing.application.PackageAdminService.PackageView;
import sk.therasuite.pricing.application.PackageAdminService.PatchPackageCommand;
import sk.therasuite.pricing.application.PayerCoverageService;
import sk.therasuite.pricing.application.PayerCoverageService.CoverageCommand;
import sk.therasuite.pricing.application.PayerCoverageService.CoverageView;
import sk.therasuite.pricing.application.PriceListContentService;
import sk.therasuite.pricing.application.PriceListContentService.DiscountCommand;
import sk.therasuite.pricing.application.PriceListContentService.DiscountView;
import sk.therasuite.pricing.application.PriceListContentService.ModifierCommand;
import sk.therasuite.pricing.application.PriceListContentService.ModifierView;
import sk.therasuite.pricing.application.PriceListContentService.RateCommand;
import sk.therasuite.pricing.application.PriceListContentService.RateView;
import sk.therasuite.pricing.application.PriceListContentService.SeasonCommand;
import sk.therasuite.pricing.application.PriceListContentService.SeasonView;
import sk.therasuite.pricing.application.PriceListContentService.SurchargeCommand;
import sk.therasuite.pricing.application.PriceListContentService.SurchargeView;
import sk.therasuite.pricing.application.PriceListService;
import sk.therasuite.pricing.application.PriceListService.CreateCommand;
import sk.therasuite.pricing.application.PriceListService.PatchCommand;
import sk.therasuite.pricing.application.PriceListService.PriceListView;

/**
 * Správa cenníkov, balíkov, úhrad platiteľov a vekových skupín (docs/HLD-cenotvorba.md kap. 8).
 * Oprávnenie {@code PRICE_LIST_EDIT} kontrolujú služby. {@code PUT} berie telo {@code {"items":
 * [...]}} a nahradí celý zoznam.
 */
@RestController
@RequestMapping("/api")
public class PriceListAdminController {

  /** Telo {@code PUT}: úplný nový zoznam položiek. */
  public record Items<T>(@NotNull List<@NotNull @Valid T> items) {}

  private final PriceListService priceLists;
  private final PriceListContentService content;
  private final PackageAdminService packages;
  private final PayerCoverageService coverages;
  private final AgeGroupService ageGroups;

  public PriceListAdminController(
      PriceListService priceLists,
      PriceListContentService content,
      PackageAdminService packages,
      PayerCoverageService coverages,
      AgeGroupService ageGroups) {
    this.priceLists = priceLists;
    this.content = content;
    this.packages = packages;
    this.coverages = coverages;
    this.ageGroups = ageGroups;
  }

  // ------------------------------------------------------------------ cenníky

  @GetMapping("/price-lists")
  public List<PriceListView> lists() {
    return priceLists.list();
  }

  @GetMapping("/price-lists/{id}")
  public PriceListView list(@PathVariable long id) {
    return priceLists.get(id);
  }

  @PostMapping("/price-lists")
  @ResponseStatus(HttpStatus.CREATED)
  public PriceListView create(@Valid @RequestBody CreateCommand body) {
    return priceLists.create(body);
  }

  @PatchMapping("/price-lists/{id}")
  public PriceListView update(@PathVariable long id, @Valid @RequestBody PatchCommand body) {
    return priceLists.update(id, body);
  }

  @PostMapping("/price-lists/{id}/copy")
  @ResponseStatus(HttpStatus.CREATED)
  public PriceListView copy(@PathVariable long id) {
    return priceLists.copy(id);
  }

  @PostMapping("/price-lists/{id}/activate")
  public PriceListView activate(@PathVariable long id) {
    return priceLists.activate(id);
  }

  @PostMapping("/price-lists/{id}/archive")
  public PriceListView archive(@PathVariable long id) {
    return priceLists.archive(id);
  }

  // ------------------------------------------------------------------ obsah cenníka

  @GetMapping("/price-lists/{id}/seasons")
  public List<SeasonView> seasons(@PathVariable long id) {
    return content.seasons(id);
  }

  @PutMapping("/price-lists/{id}/seasons")
  public List<SeasonView> putSeasons(
      @PathVariable long id, @Valid @RequestBody Items<SeasonCommand> body) {
    return content.putSeasons(id, body.items());
  }

  @GetMapping("/price-lists/{id}/rates")
  public List<RateView> rates(@PathVariable long id) {
    return content.rates(id);
  }

  @PutMapping("/price-lists/{id}/rates")
  public List<RateView> putRates(
      @PathVariable long id, @Valid @RequestBody Items<RateCommand> body) {
    return content.putRates(id, body.items());
  }

  @GetMapping("/price-lists/{id}/modifiers")
  public List<ModifierView> modifiers(@PathVariable long id) {
    return content.modifiers(id);
  }

  @PutMapping("/price-lists/{id}/modifiers")
  public List<ModifierView> putModifiers(
      @PathVariable long id, @Valid @RequestBody Items<ModifierCommand> body) {
    return content.putModifiers(id, body.items());
  }

  @GetMapping("/price-lists/{id}/surcharges")
  public List<SurchargeView> surcharges(@PathVariable long id) {
    return content.surcharges(id);
  }

  @PutMapping("/price-lists/{id}/surcharges")
  public List<SurchargeView> putSurcharges(
      @PathVariable long id, @Valid @RequestBody Items<SurchargeCommand> body) {
    return content.putSurcharges(id, body.items());
  }

  @GetMapping("/price-lists/{id}/discounts")
  public List<DiscountView> discounts(@PathVariable long id) {
    return content.discounts(id);
  }

  @PutMapping("/price-lists/{id}/discounts")
  public List<DiscountView> putDiscounts(
      @PathVariable long id, @Valid @RequestBody Items<DiscountCommand> body) {
    return content.putDiscounts(id, body.items());
  }

  // ------------------------------------------------------------------ balíky

  @GetMapping("/packages")
  public List<PackageView> packages() {
    return packages.list();
  }

  @GetMapping("/packages/{id}")
  public PackageView pkg(@PathVariable long id) {
    return packages.get(id);
  }

  @PostMapping("/packages")
  @ResponseStatus(HttpStatus.CREATED)
  public PackageView createPackage(@Valid @RequestBody CreatePackageCommand body) {
    return packages.create(body);
  }

  @PatchMapping("/packages/{id}")
  public PackageView updatePackage(
      @PathVariable long id, @Valid @RequestBody PatchPackageCommand body) {
    return packages.update(id, body);
  }

  @GetMapping("/packages/{id}/items")
  public List<ItemView> items(@PathVariable long id) {
    return packages.items(id);
  }

  @PutMapping("/packages/{id}/items")
  public List<ItemView> putItems(
      @PathVariable long id, @Valid @RequestBody Items<ItemCommand> body) {
    return packages.putItems(id, body.items());
  }

  // ------------------------------------------------------------------ úhrady a vekové skupiny

  @GetMapping("/payers/{id}/coverage")
  public List<CoverageView> payerCoverage(@PathVariable long id) {
    return coverages.get(id);
  }

  @PutMapping("/payers/{id}/coverage")
  public List<CoverageView> putPayerCoverage(
      @PathVariable long id, @Valid @RequestBody Items<CoverageCommand> body) {
    return coverages.put(id, body.items());
  }

  @GetMapping("/age-groups")
  public List<AgeGroupView> ageGroups() {
    return ageGroups.list();
  }

  @PutMapping("/age-groups")
  public List<AgeGroupView> putAgeGroups(@Valid @RequestBody Items<AgeGroupCommand> body) {
    return ageGroups.put(body.items());
  }
}

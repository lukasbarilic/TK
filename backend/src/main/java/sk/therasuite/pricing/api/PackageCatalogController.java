package sk.therasuite.pricing.api;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sk.therasuite.pricing.application.PackageCatalogService;
import sk.therasuite.pricing.application.PackageCatalogService.CatalogPackageView;

/** Katalóg aktívnych balíkov pre recepciu; oprávnenie kontroluje služba. */
@RestController
@RequestMapping("/api/catalog/packages")
public class PackageCatalogController {

  private final PackageCatalogService service;

  public PackageCatalogController(PackageCatalogService service) {
    this.service = service;
  }

  @GetMapping
  public List<CatalogPackageView> packages() {
    return service.activePackages();
  }
}

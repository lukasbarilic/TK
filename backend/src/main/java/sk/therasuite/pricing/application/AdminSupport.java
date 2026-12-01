package sk.therasuite.pricing.application;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.HttpStatus;
import sk.therasuite.shared.BaseEntity;
import sk.therasuite.shared.application.ApiException;

/** Spoločné pomôcky správy cenníkových dát. */
final class AdminSupport {

  private AdminSupport() {}

  static ApiException invalid(String message) {
    return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", message);
  }

  static ApiException notFound(String message) {
    return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", message);
  }

  static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  /**
   * Zosúladí uložené entity so zoznamom z požiadavky (PUT): položka s {@code id} sa upraví, bez
   * {@code id} sa založí, neuvedené sa zmažú. Zmeny idú cez entity, takže ich audit zapíše s
   * hodnotami pred a po.
   */
  static <E extends BaseEntity, C> List<E> sync(
      List<E> existing,
      List<C> commands,
      Function<C, Long> idOf,
      Function<C, E> create,
      BiConsumer<E, C> update,
      JpaRepository<E, Long> repository) {
    Map<Long, E> byId = new HashMap<>();
    existing.forEach(e -> byId.put(e.getId(), e));
    Set<Long> kept = new HashSet<>();
    for (C cmd : commands) {
      Long id = idOf.apply(cmd);
      if (id != null) {
        if (!byId.containsKey(id)) {
          throw invalid("Položka " + id + " nepatrí do tohto zoznamu.");
        }
        if (!kept.add(id)) {
          throw invalid("Položka " + id + " je v zozname viackrát.");
        }
      }
    }
    List<E> removed = existing.stream().filter(e -> !kept.contains(e.getId())).toList();
    repository.deleteAll(removed);
    repository.flush();
    List<E> result = new ArrayList<>();
    for (C cmd : commands) {
      Long id = idOf.apply(cmd);
      if (id == null) {
        result.add(repository.save(create.apply(cmd)));
      } else {
        E entity = byId.get(id);
        update.accept(entity, cmd);
        result.add(entity);
      }
    }
    repository.flush();
    return result;
  }

  /** Vyhodí chybu, ak sa v zozname opakuje kľúč. */
  static <C> void requireUnique(List<C> items, Function<C, ?> key, String what) {
    Set<Object> seen = new HashSet<>();
    for (C item : items) {
      if (!seen.add(key.apply(item))) {
        throw invalid(what + " sa v zozname opakuje: " + key.apply(item));
      }
    }
  }
}

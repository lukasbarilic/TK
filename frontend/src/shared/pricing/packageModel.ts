import type { TFunction } from 'i18next';
import { errorText } from '../api/errorText';
import { ApiError } from '../api/errors';
import type { CatalogPackage } from '../api/pricing';

/** Balík vybraný alebo upravovaný v dialógu; `guestKey` prázdny = celá karta. */
export interface PackageDraft {
  packageId: number;
  guestKey: string;
  dateFrom: string;
  dateTo: string;
}

export const KIND_ORDER = ['STANDARD', 'COVERED', 'ADDON'] as const;

/** Balíky katalógu zoskupené podľa druhu (základný, hradený, doplnkový); prázdne skupiny sa vynechajú. */
export function groupByKind(catalog: CatalogPackage[]): { kind: string; items: CatalogPackage[] }[] {
  return KIND_ORDER.map((kind) => ({ kind, items: catalog.filter((p) => p.kind === kind) })).filter((g) => g.items.length > 0);
}

/** Obdobie je platné: začiatok pred koncom a v hraniciach termínu karty (ak je známy). */
export function periodValid(from: string, to: string, term?: { from?: string; to?: string }): boolean {
  if (!from || !to || from >= to) return false;
  if (term?.from && from < term.from) return false;
  if (term?.to && to > term.to) return false;
  return true;
}

/** Text chyby pri balíkoch: konkrétne slovenské hlásenie servera pri neplatnom vstupe (obdobie, balík), inak podľa kódu. */
export function packageErrorText(t: TFunction, e: unknown): string {
  if (e instanceof ApiError && e.code === 'VALIDATION_FAILED' && e.detail) return e.detail;
  return errorText(t, e);
}

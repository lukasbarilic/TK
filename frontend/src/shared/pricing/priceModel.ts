import type { PriceLine, PriceView, PriceWarning } from '../api/pricing';

export interface GuestCoverageInfo {
  from: string;
  to: string;
  /** Prvý deň, od ktorého platí klient (noc mimo schváleného obdobia), ak ho kalkulácia hlási. */
  clientFrom?: string;
}

/** Krytie hosťa odvodené z riadkov `COVERAGE` (od najskoršieho dňa po koniec posledného riadka). */
export function coverageOf(price: PriceView | undefined, guestId: number | undefined): GuestCoverageInfo | undefined {
  if (!price || guestId === undefined) return undefined;
  const rows = (price.lines ?? []).filter((l) => l.kind === 'COVERAGE' && l.guestId === guestId && l.dateFrom && l.dateTo);
  if (rows.length === 0) return undefined;
  const from = rows.map((l) => l.dateFrom as string).sort()[0];
  const to = rows.map((l) => l.dateTo as string).sort().reverse()[0];
  const ended = (price.warnings ?? []).filter((w: PriceWarning) => w.code === 'COVERAGE_ENDED' && w.guestId === guestId && w.date);
  return { from, to, clientFrom: ended.map((w) => w.date as string).sort()[0] };
}

/** Riadky karty zoskupené podľa hosťa (`undefined` = riadky celej karty); poradie podľa prvého výskytu. */
export function linesByGuest(lines: PriceLine[]): { guestId: number | undefined; lines: PriceLine[] }[] {
  const groups = new Map<number | undefined, PriceLine[]>();
  for (const l of lines) groups.set(l.guestId, [...(groups.get(l.guestId) ?? []), l]);
  return [...groups.entries()].map(([guestId, ls]) => ({ guestId, lines: ls }));
}

/** Rozdiel celkovej ceny karty pred a po zmene; `undefined`, ak sa nezmenila alebo sa nedá určiť. */
export interface PriceDiff {
  before: number;
  after: number;
}

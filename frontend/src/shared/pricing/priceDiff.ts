import { loadPrice } from '../api/pricing';
import type { PriceDiff } from './priceModel';

const totalOf = async (reservationId: number): Promise<number | undefined> => {
  try {
    return (await loadPrice(reservationId)).total;
  } catch {
    return undefined; // cena nikdy nezablokuje zmenu ubytovania
  }
};

/**
 * Vykoná zmenu ubytovania a porovná celkovú cenu karty pred ňou a po nej (server ju prepočíta v tej istej
 * transakcii). Zmena ceny sa vráti cez `onDiff`; chyba pri čítaní ceny zmenu neovplyvní.
 */
export async function withPriceDiff<T>(
  reservationId: number | undefined,
  enabled: boolean,
  action: () => Promise<T>,
  onDiff: (d: PriceDiff) => void,
): Promise<T> {
  const track = enabled && reservationId !== undefined;
  const before = track ? await totalOf(reservationId) : undefined;
  const result = await action();
  if (track && before !== undefined) {
    const after = await totalOf(reservationId);
    if (after !== undefined && after !== before) onDiff({ before, after });
  }
  return result;
}

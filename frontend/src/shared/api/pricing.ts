import { apiCall } from './client';
import { ApiError } from './errors';
import type { components } from './schema';

export type PriceView = components['schemas']['PriceView'];
export type PriceLine = components['schemas']['PriceLineView'];
export type PriceWarning = components['schemas']['PriceWarningView'];
export type GuestCoverage = components['schemas']['CoverageView'];
export type CoverageCommand = components['schemas']['CoverageCommand'];
export type QuoteBody = components['schemas']['QuoteCommand'];
export type CardPackage = components['schemas']['ReservationPackageView'];
export type CatalogPackage = components['schemas']['CatalogPackageView'];
export type QuotePackage = components['schemas']['QuotePackage'];

/** Aktívne poisťovne z číselníka platiteľov. */
export const loadInsurers = async () =>
  (await apiCall('get', '/api/catalog/payers')).data.filter((p) => p.type === 'INSURER' && p.active !== false);

/** Kalkulácia karty (`PRICE_VIEW`). */
export const loadPrice = async (reservationId: number): Promise<PriceView> =>
  (await apiCall('get', '/api/reservations/{id}/price', { path: { id: reservationId } })).data;

/** Prepočet zmenených a chýbajúcich riadkov, aj pri neaktuálnej cene (`PRICE_EDIT`). */
export const recalculatePrice = async (reservationId: number): Promise<PriceView> =>
  (await apiCall('post', '/api/reservations/{id}/price/recalculate', { path: { id: reservationId } })).data;

/** Krytie hosťa; hosť bez krytia (404) vráti `null`. */
export async function loadCoverage(reservationId: number, guestId: number): Promise<GuestCoverage | null> {
  try {
    return (await apiCall('get', '/api/reservations/{id}/guests/{guestId}/coverage', { path: { id: reservationId, guestId } })).data;
  } catch (e) {
    if (e instanceof ApiError && e.status === 404) return null;
    throw e;
  }
}

export const saveCoverage = async (reservationId: number, guestId: number, body: CoverageCommand): Promise<GuestCoverage> =>
  (await apiCall('put', '/api/reservations/{id}/guests/{guestId}/coverage', { path: { id: reservationId, guestId }, body })).data;

export async function removeCoverage(reservationId: number, guestId: number): Promise<void> {
  await apiCall('delete', '/api/reservations/{id}/guests/{guestId}/coverage', { path: { id: reservationId, guestId } });
}

/** Balíky karty (`PRICE_EDIT`); navrhnuté majú `source = AUTO`. */
export const loadCardPackages = async (reservationId: number): Promise<CardPackage[]> =>
  (await apiCall('get', '/api/reservations/{id}/packages', { path: { id: reservationId } })).data;

/** Nahradí balíky karty zoznamom: balík v zozname je potvrdený, chýbajúci odobraný. */
export const replaceCardPackages = async (reservationId: number, packages: CardPackage[]): Promise<CardPackage[]> =>
  (
    await apiCall('put', '/api/reservations/{id}/packages', {
      path: { id: reservationId },
      body: {
        packages: packages.map((p) => ({
          guestId: p.guestId,
          packageId: p.packageId as number,
          dateFrom: p.dateFrom as string,
          dateTo: p.dateTo as string,
        })),
      },
    })
  ).data;

/** Ponuka ceny pred založením karty (`POST /api/pricing/quote`, `PRICE_VIEW`); nič sa neukladá. */
export const quotePrice = async (body: QuoteBody): Promise<PriceView> =>
  (await apiCall('post', '/api/pricing/quote', { body })).data;

/** Katalóg aktívnych balíkov bez cien (`PRICE_VIEW` alebo `PRICE_EDIT`); admin zoznam `/api/packages` sa tu nepoužíva. */
export const loadCatalogPackages = async (): Promise<CatalogPackage[]> => (await apiCall('get', '/api/catalog/packages')).data;

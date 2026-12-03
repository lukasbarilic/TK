import { apiCall } from './client';
import type { components } from './schema';

type S = components['schemas'];
export type PriceList = S['PriceListView'];
export type PriceListCreate = S['PriceListCreateCommand'];
export type PriceListPatch = S['PriceListPatchCommand'];
export type Season = S['SeasonView'];
export type SeasonCmd = S['SeasonCommand'];
export type Rate = S['RateView'];
export type RateCmd = S['RateCommand'];
export type Modifier = S['ModifierView'];
export type ModifierCmd = S['ModifierCommand'];
export type Surcharge = S['SurchargeView'];
export type SurchargeCmd = S['SurchargeCommand'];
export type Discount = S['DiscountView'];
export type DiscountCmd = S['DiscountCommand'];
export type PricePackage = S['PackageView'];
export type PackageCreate = S['PackageCreateCommand'];
export type PackagePatch = S['PackagePatchCommand'];
export type PackageItem = S['PackageItemView'];
export type PackageItemCmd = S['PackageItemCommand'];
export type PayerCoverage = S['PayerCoverageView'];
export type PayerCoverageCmd = S['PayerCoverageCommand'];
export type AgeGroup = S['AgeGroupView'];
export type AgeGroupCmd = S['AgeGroupCommand'];
export type RoomCategory = S['RoomCategoryView'];
export type RoomCategoryCreate = S['CreateRoomCategoryCommand'];
export type RoomCategoryPatch = S['PatchRoomCategoryCommand'];
export type BaseCategory = S['BaseCategoryView'];

// Správa cenníkov, balíkov, úhrad a vekových skupín (`PRICE_LIST_EDIT`, HLD-cenotvorba kap. 8).
export const listPriceLists = async (): Promise<PriceList[]> => (await apiCall('get', '/api/price-lists')).data;
export const getPriceList = async (id: number): Promise<PriceList> =>
  (await apiCall('get', '/api/price-lists/{id}', { path: { id } })).data;
export const createPriceList = async (body: PriceListCreate): Promise<PriceList> =>
  (await apiCall('post', '/api/price-lists', { body })).data;
export const patchPriceList = async (id: number, body: PriceListPatch): Promise<PriceList> =>
  (await apiCall('patch', '/api/price-lists/{id}', { path: { id }, body })).data;
export const copyPriceList = async (id: number): Promise<PriceList> =>
  (await apiCall('post', '/api/price-lists/{id}/copy', { path: { id } })).data;
export const activatePriceList = async (id: number): Promise<PriceList> =>
  (await apiCall('post', '/api/price-lists/{id}/activate', { path: { id } })).data;
export const archivePriceList = async (id: number): Promise<PriceList> =>
  (await apiCall('post', '/api/price-lists/{id}/archive', { path: { id } })).data;

export const listSeasons = async (id: number): Promise<Season[]> =>
  (await apiCall('get', '/api/price-lists/{id}/seasons', { path: { id } })).data;
export const putSeasons = async (id: number, items: SeasonCmd[]): Promise<Season[]> =>
  (await apiCall('put', '/api/price-lists/{id}/seasons', { path: { id }, body: { items } })).data;
export const listRates = async (id: number): Promise<Rate[]> =>
  (await apiCall('get', '/api/price-lists/{id}/rates', { path: { id } })).data;
export const putRates = async (id: number, items: RateCmd[]): Promise<Rate[]> =>
  (await apiCall('put', '/api/price-lists/{id}/rates', { path: { id }, body: { items } })).data;
export const listModifiers = async (id: number): Promise<Modifier[]> =>
  (await apiCall('get', '/api/price-lists/{id}/modifiers', { path: { id } })).data;
export const putModifiers = async (id: number, items: ModifierCmd[]): Promise<Modifier[]> =>
  (await apiCall('put', '/api/price-lists/{id}/modifiers', { path: { id }, body: { items } })).data;
export const listSurcharges = async (id: number): Promise<Surcharge[]> =>
  (await apiCall('get', '/api/price-lists/{id}/surcharges', { path: { id } })).data;
export const putSurcharges = async (id: number, items: SurchargeCmd[]): Promise<Surcharge[]> =>
  (await apiCall('put', '/api/price-lists/{id}/surcharges', { path: { id }, body: { items } })).data;
export const listDiscounts = async (id: number): Promise<Discount[]> =>
  (await apiCall('get', '/api/price-lists/{id}/discounts', { path: { id } })).data;
export const putDiscounts = async (id: number, items: DiscountCmd[]): Promise<Discount[]> =>
  (await apiCall('put', '/api/price-lists/{id}/discounts', { path: { id }, body: { items } })).data;

export const listPackages = async (): Promise<PricePackage[]> => (await apiCall('get', '/api/packages')).data;
export const createPackage = async (body: PackageCreate): Promise<PricePackage> =>
  (await apiCall('post', '/api/packages', { body })).data;
export const patchPackage = async (id: number, body: PackagePatch): Promise<PricePackage> =>
  (await apiCall('patch', '/api/packages/{id}', { path: { id }, body })).data;
export const listPackageItems = async (id: number): Promise<PackageItem[]> =>
  (await apiCall('get', '/api/packages/{id}/items', { path: { id } })).data;
export const putPackageItems = async (id: number, items: PackageItemCmd[]): Promise<PackageItem[]> =>
  (await apiCall('put', '/api/packages/{id}/items', { path: { id }, body: { items } })).data;

export const listPayerCoverage = async (payerId: number): Promise<PayerCoverage[]> =>
  (await apiCall('get', '/api/payers/{id}/coverage', { path: { id: payerId } })).data;
export const putPayerCoverage = async (payerId: number, items: PayerCoverageCmd[]): Promise<PayerCoverage[]> =>
  (await apiCall('put', '/api/payers/{id}/coverage', { path: { id: payerId }, body: { items } })).data;

export const listAgeGroups = async (): Promise<AgeGroup[]> => (await apiCall('get', '/api/age-groups')).data;
export const putAgeGroups = async (items: AgeGroupCmd[]): Promise<AgeGroup[]> =>
  (await apiCall('put', '/api/age-groups', { body: { items } })).data;

/** Všetky kategórie izieb vrátane neaktívnych; výber pre nové sadzby filtruje volajúci (`useReferenceData`). */
export const listRoomCategories = async (): Promise<RoomCategory[]> =>
  (await apiCall('get', '/api/catalog/room-categories')).data;
export const createRoomCategory = async (body: RoomCategoryCreate): Promise<RoomCategory> =>
  (await apiCall('post', '/api/catalog/room-categories', { body })).data;
export const patchRoomCategory = async (id: number, body: RoomCategoryPatch): Promise<RoomCategory> =>
  (await apiCall('patch', '/api/catalog/room-categories/{id}', { path: { id }, body })).data;
export const listBaseCategories = async (): Promise<BaseCategory[]> =>
  (await apiCall('get', '/api/catalog/base-categories')).data;
export const listPayers = async () =>
  (await apiCall('get', '/api/catalog/payers')).data.filter((p) => p.active !== false);

import type { TFunction } from 'i18next';
import { useQuery } from '@tanstack/react-query';
import { queryKeys } from '../../shared/api/queryKeys';
import { listAgeGroups, listPackages, listRoomCategories } from '../../shared/api/priceLists';
import type { Option } from './ListEditor';

/** Voľby z hodnôt číselníka; popisy sú v `priceAdmin.enum.<predpona>.<hodnota>`. */
export const enumOptions = (t: TFunction, prefix: string, values: readonly string[]): Option[] =>
  values.map((v) => ({ value: v, label: t(`priceAdmin.enum.${prefix}.${v}`) }));

/** Referenčné údaje pre výber v editoroch: kategórie izieb, balíky a vekové skupiny. */
export function useReferenceData() {
  const categories = useQuery({ queryKey: queryKeys.pricingCategories, queryFn: listRoomCategories });
  const packages = useQuery({ queryKey: queryKeys.pricingPackages, queryFn: listPackages });
  const ageGroups = useQuery({ queryKey: queryKeys.pricingAgeGroups, queryFn: listAgeGroups });
  return {
    /** Prvá chyba načítania; bez nej by výber ticho ostal prázdny. */
    error: categories.error ?? packages.error ?? ageGroups.error,
    categoriesEmpty: categories.isSuccess && categories.data.length === 0,
    categoryOptions: (categories.data ?? []).map((c): Option => ({ value: String(c.id), label: c.name ?? c.code ?? String(c.id) })),
    packageOptions: (packages.data ?? []).map((p): Option => ({ value: String(p.id), label: p.name })),
    ageGroupOptions: (ageGroups.data ?? []).map((g): Option => ({ value: g.code, label: g.name })),
  };
}

import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { loadCatalogPackages } from '../api/pricing';
import { queryKeys } from '../api/queryKeys';

/** Katalóg aktívnych balíkov a funkcia na názov balíka; neaktívny (už nie v katalógu) sa zobrazí ako „balík č. {id}“. */
export function useCatalogPackages(enabled: boolean) {
  const { t } = useTranslation();
  const query = useQuery({ queryKey: queryKeys.catalogPackages, queryFn: loadCatalogPackages, enabled, retry: false, staleTime: 60_000 });
  const nameOf = (id: number | undefined): string =>
    (query.data ?? []).find((p) => p.id === id)?.name ?? t('price.packageNo', { id });
  return { ...query, nameOf };
}

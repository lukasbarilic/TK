import { Alert, Button, Group, Stack, Text } from '@mantine/core';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { loadCardPackages, replaceCardPackages, type CardPackage } from '../api/pricing';
import { queryKeys } from '../api/queryKeys';
import { WriteAction } from '../offline';
import { periodOf } from './format';
import { PackageEditModal } from './PackageEditModal';
import { packageErrorText, type PackageDraft } from './packageModel';
import type { PriceGuest } from './PriceSection';
import type { useCatalogPackages } from './useCatalogPackages';

type Catalog = ReturnType<typeof useCatalogPackages>;

const sameRow = (a: CardPackage, b: CardPackage) => a.id !== undefined && a.id === b.id;

/**
 * Balíky karty (len s `PRICE_EDIT`): názov z katalógu, hosť alebo „celá karta“, obdobie a zdroj. Pridanie, zmena a odobratie
 * ručných balíkov, potvrdenie alebo odobratie navrhnutých (`AUTO`). Každá zmena nahrádza celý zoznam (`PUT`) a prepočíta cenu.
 */
export function CardPackages({
  reservationId,
  guests,
  dateFrom,
  dateTo,
  catalog,
}: {
  reservationId: number;
  guests: PriceGuest[];
  dateFrom?: string;
  dateTo?: string;
  catalog: Catalog;
}) {
  const { t } = useTranslation();
  const client = useQueryClient();
  const list = useQuery({ queryKey: queryKeys.reservationPackages(reservationId), queryFn: () => loadCardPackages(reservationId), retry: false });
  /** `null` = dialóg pridania, riadok = úprava, `undefined` = zatvorené. */
  const [editing, setEditing] = useState<CardPackage | null | undefined>();
  const save = useMutation({
    mutationFn: (next: CardPackage[]) => replaceCardPackages(reservationId, next),
    onSuccess: async () => {
      setEditing(undefined);
      await client.invalidateQueries({ queryKey: queryKeys.prices });
    },
  });
  const all = list.data ?? [];
  const suggestedCount = all.filter((p) => p.source === 'AUTO').length;
  const who = (p: CardPackage) => (p.guestId === undefined ? t('price.cardLines') : (guests.find((g) => g.id === p.guestId)?.name ?? t('price.guestUnknown')));

  const toRow = (d: PackageDraft): CardPackage => ({
    guestId: d.guestKey === '' ? undefined : Number(d.guestKey),
    packageId: d.packageId,
    dateFrom: d.dateFrom,
    dateTo: d.dateTo,
    source: 'MANUAL',
  });
  const submit = (d: PackageDraft) =>
    save.mutate(editing ? all.map((p) => (sameRow(p, editing) ? toRow(d) : p)) : [...all, toRow(d)]);
  const openDialog = (p: CardPackage | null) => {
    save.reset();
    setEditing(p);
  };

  return (
    <Stack gap={4} data-testid="card-packages">
      <Group justify="space-between">
        <Text size="sm" fw={600}>{t('price.packages.title')}</Text>
        <WriteAction>
          <Button size="compact-sm" variant="light" onClick={() => openDialog(null)} data-testid="add-package">{t('price.packages.add')}</Button>
        </WriteAction>
      </Group>
      {list.isError && <Alert color="red" p="xs">{t('errors.generic')}</Alert>}
      {list.data && all.length === 0 && <Text size="xs" c="dimmed">{t('price.packages.none')}</Text>}
      {all.map((p) => (
        <Group key={p.id} justify="space-between" wrap="nowrap" data-testid={p.source === 'AUTO' ? 'suggested-package' : 'card-package'}>
          <Text size="xs">
            {catalog.nameOf(p.packageId)} · {who(p)} · {periodOf(p)} · {t(`price.packages.source.${p.source === 'AUTO' ? 'AUTO' : 'MANUAL'}`)}
          </Text>
          <Group gap={4} wrap="nowrap">
            <WriteAction>
              <Button size="compact-xs" variant="subtle" onClick={() => openDialog(p)} aria-label={`${t('price.packages.edit')}: ${catalog.nameOf(p.packageId)}`}>
                {t('price.packages.edit')}
              </Button>
            </WriteAction>
            {p.source === 'AUTO' && (
              <WriteAction>
                <Button size="compact-xs" variant="subtle" color="red" loading={save.isPending} onClick={() => save.mutate(all.filter((x) => !sameRow(x, p)))}>
                  {t('price.packages.remove')}
                </Button>
              </WriteAction>
            )}
          </Group>
        </Group>
      ))}
      {suggestedCount > 0 && (
        <Group>
          <WriteAction>
            <Button size="compact-sm" variant="light" loading={save.isPending} onClick={() => save.mutate(all)} data-testid="confirm-packages">
              {t('price.packages.confirm')}
            </Button>
          </WriteAction>
        </Group>
      )}
      {save.isError && editing === undefined && <Alert color="red" data-testid="packages-error">{packageErrorText(t, save.error)}</Alert>}
      {editing !== undefined && (
        <PackageEditModal
          catalog={catalog.data}
          loading={catalog.isPending}
          loadError={catalog.isError}
          guests={guests.map((g) => ({ value: String(g.id), label: g.name }))}
          term={{ from: dateFrom, to: dateTo }}
          initial={
            editing
              ? { packageId: editing.packageId as number, guestKey: editing.guestId === undefined ? '' : String(editing.guestId), dateFrom: editing.dateFrom as string, dateTo: editing.dateTo as string }
              : undefined
          }
          pending={save.isPending}
          error={save.isError ? packageErrorText(t, save.error) : undefined}
          onSubmit={submit}
          onRemove={editing ? () => save.mutate(all.filter((x) => !sameRow(x, editing))) : undefined}
          onClose={() => setEditing(undefined)}
        />
      )}
    </Stack>
  );
}

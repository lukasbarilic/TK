import { Button, Group, Stack, Text, Title } from '@mantine/core';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { WriteAction } from '../../shared/offline';
import { PackageEditModal, type PackageGuestOption } from '../../shared/pricing/PackageEditModal';
import type { PackageDraft } from '../../shared/pricing/packageModel';
import { periodOf } from '../../shared/pricing/format';
import type { useCatalogPackages } from '../../shared/pricing/useCatalogPackages';

/**
 * Balíky hostí a celej karty vybrané pri vytváraní karty. Vstupujú do ponuky ceny a po založení karty sa uložia
 * (`PUT /api/reservations/{id}/packages`). Hosť sa identifikuje kľúčom riadka formulára, nie poradím (hostia sa dajú odoberať).
 */
export function NewReservationPackages({
  rows,
  onChange,
  guests,
  term,
  catalog,
}: {
  rows: PackageDraft[];
  onChange: (rows: PackageDraft[]) => void;
  guests: PackageGuestOption[];
  term: { from?: string; to?: string };
  catalog: ReturnType<typeof useCatalogPackages>;
}) {
  const { t } = useTranslation();
  /** `null` = pridanie, číslo = index upravovaného riadka. */
  const [editing, setEditing] = useState<number | null | undefined>();
  const who = (key: string) => (key === '' ? t('price.cardLines') : (guests.find((g) => g.value === key)?.label ?? t('price.guestUnknown')));
  const submit = (d: PackageDraft) => {
    onChange(typeof editing === 'number' ? rows.map((r, i) => (i === editing ? d : r)) : [...rows, d]);
    setEditing(undefined);
  };

  return (
    <Stack gap="xs" data-testid="section-packages">
      <Group justify="space-between">
        <Title order={4}>{t('newReservation.packages.title')}</Title>
        <WriteAction>
          <Button size="compact-sm" variant="light" onClick={() => setEditing(null)} data-testid="new-add-package">{t('price.packages.add')}</Button>
        </WriteAction>
      </Group>
      {rows.length === 0 && <Text size="sm" c="dimmed">{t('newReservation.packages.none')}</Text>}
      {rows.map((r, i) => (
        <Group key={`${r.packageId}-${r.guestKey}-${r.dateFrom}-${i}`} justify="space-between" wrap="nowrap" data-testid="new-package">
          <Text size="sm">
            {catalog.nameOf(r.packageId)} · {who(r.guestKey)} · {periodOf(r)}
          </Text>
          <Button size="compact-xs" variant="subtle" onClick={() => setEditing(i)}>{t('price.packages.edit')}</Button>
        </Group>
      ))}
      {editing !== undefined && (
        <PackageEditModal
          catalog={catalog.data}
          loading={catalog.isPending}
          loadError={catalog.isError}
          guests={guests}
          term={term}
          initial={typeof editing === 'number' ? rows[editing] : undefined}
          onSubmit={submit}
          onRemove={typeof editing === 'number' ? () => { onChange(rows.filter((_, i) => i !== editing)); setEditing(undefined); } : undefined}
          onClose={() => setEditing(undefined)}
        />
      )}
    </Stack>
  );
}

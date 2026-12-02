import { Alert, Button, Group, Loader, Modal, NativeSelect, Stack, Text, TextInput } from '@mantine/core';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import type { CatalogPackage } from '../api/pricing';
import { WriteAction } from '../offline';
import { groupByKind, periodValid, type PackageDraft } from './packageModel';

export interface PackageGuestOption {
  value: string;
  label: string;
}

/**
 * Pridanie alebo úprava balíka karty: balík z katalógu (podľa druhu), hosť alebo celá karta a obdobie
 * (predvolene termín karty). Pri výbere sa ukáže minimálna a maximálna dĺžka balíka.
 */
export function PackageEditModal({
  catalog,
  loading,
  loadError,
  guests,
  term,
  initial,
  pending,
  error,
  onSubmit,
  onRemove,
  onClose,
}: {
  catalog: CatalogPackage[] | undefined;
  loading?: boolean;
  loadError?: boolean;
  guests: PackageGuestOption[];
  term: { from?: string; to?: string };
  /** Upravovaný balík; bez neho ide o pridanie. */
  initial?: PackageDraft;
  pending?: boolean;
  error?: string;
  onSubmit: (draft: PackageDraft) => void;
  onRemove?: () => void;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const [packageId, setPackageId] = useState(initial ? String(initial.packageId) : '');
  const [guestKey, setGuestKey] = useState(initial?.guestKey ?? '');
  const [from, setFrom] = useState(initial?.dateFrom ?? term.from ?? '');
  const [to, setTo] = useState(initial?.dateTo ?? term.to ?? '');
  const selected = (catalog ?? []).find((p) => String(p.id) === packageId);
  const inTerm = periodValid(from, to, term);
  const valid = packageId !== '' && inTerm;
  const lengthHint =
    selected && (selected.minNights !== undefined || selected.maxNights !== undefined)
      ? t('price.packages.length', { min: selected.minNights ?? '–', max: selected.maxNights ?? '–' })
      : undefined;
  // Upravovaný balík už nemusí byť v katalógu (neaktívny); ponúkne sa ako „balík č. {id}“, aby sa dal odobrať.
  const missing = initial && catalog && !catalog.some((p) => p.id === initial.packageId);

  return (
    <Modal opened onClose={onClose} title={t(initial ? 'price.packages.editTitle' : 'price.packages.addTitle')} centered>
      {loading && <Loader size="sm" />}
      {loadError && <Alert color="red" data-testid="package-catalog-error">{t('errors.generic')}</Alert>}
      {catalog && (
        <Stack>
          <NativeSelect
            label={t('price.packages.package')}
            value={packageId}
            onChange={(e) => setPackageId(e.currentTarget.value)}
            data={[
              { value: '', label: t('price.packages.choose') },
              ...(missing && initial ? [{ value: String(initial.packageId), label: t('price.packageNo', { id: initial.packageId }) }] : []),
              ...groupByKind(catalog).map((g) => ({
                group: t(`price.packages.kind.${g.kind}`),
                items: g.items.map((p) => ({ value: String(p.id), label: p.name ?? p.code ?? String(p.id) })),
              })),
            ]}
          />
          {lengthHint && <Text size="xs" c="dimmed" data-testid="package-length">{lengthHint}</Text>}
          <NativeSelect
            label={t('price.packages.guest')}
            value={guestKey}
            onChange={(e) => setGuestKey(e.currentTarget.value)}
            data={[{ value: '', label: t('price.cardLines') }, ...guests]}
          />
          <Group grow align="flex-start">
            <TextInput label={t('price.packages.from')} type="date" value={from} min={term.from} max={term.to} onChange={(e) => setFrom(e.currentTarget.value)} />
            <TextInput
              label={t('price.packages.to')}
              type="date"
              value={to}
              min={term.from}
              max={term.to}
              onChange={(e) => setTo(e.currentTarget.value)}
              error={from && to && !inTerm ? t('price.packages.invalidPeriod') : undefined}
            />
          </Group>
          {error && <Alert color="red" data-testid="package-error">{error}</Alert>}
          <Group justify="space-between">
            {onRemove ? (
              <WriteAction>
                <Button variant="subtle" color="red" loading={pending} onClick={onRemove}>{t('price.packages.removePackage')}</Button>
              </WriteAction>
            ) : (
              <span />
            )}
            <Group>
              <Button variant="default" onClick={onClose}>{t('confirm.cancel')}</Button>
              <WriteAction>
                <Button disabled={!valid} loading={pending} onClick={() => onSubmit({ packageId: Number(packageId), guestKey, dateFrom: from, dateTo: to })}>
                  {t('price.packages.save')}
                </Button>
              </WriteAction>
            </Group>
          </Group>
        </Stack>
      )}
    </Modal>
  );
}

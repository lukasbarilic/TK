import { Alert, Button, Group, Loader, Modal, NativeSelect, Stack, TextInput } from '@mantine/core';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { errorText } from '../api/errorText';
import { loadCoverage, loadInsurers, removeCoverage, saveCoverage, type GuestCoverage } from '../api/pricing';
import { queryKeys } from '../api/queryKeys';
import { WriteAction } from '../offline';

/** Úprava krytia hosťa poisťovňou: poisťovňa, číslo potvrdenia, schválené obdobie; alebo odobratie krytia (samoplatca). */
export function CoverageEditModal({
  reservationId,
  guestId,
  guestName,
  defaultFrom,
  defaultTo,
  onClose,
}: {
  reservationId: number;
  guestId: number;
  guestName: string;
  /** Predvolené obdobie (termín karty), ak hosť zatiaľ nemá krytie. */
  defaultFrom?: string;
  defaultTo?: string;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const current = useQuery({ queryKey: queryKeys.coverage(reservationId, guestId), queryFn: () => loadCoverage(reservationId, guestId), retry: false });
  const insurers = useQuery({ queryKey: ['catalog', 'insurers'], queryFn: loadInsurers, retry: false });
  return (
    <Modal opened onClose={onClose} title={t('price.coverage.editTitle', { name: guestName })} centered>
      {(current.isPending || insurers.isPending) && <Loader size="sm" />}
      {(current.isError || insurers.isError) && <Alert color="red">{t('errors.generic')}</Alert>}
      {current.data !== undefined && insurers.data && (
        <CoverageForm
          key={current.data?.payerId ?? 'none'}
          reservationId={reservationId}
          guestId={guestId}
          current={current.data}
          insurers={insurers.data.map((p) => ({ value: String(p.id), label: p.name ?? '' }))}
          defaultFrom={defaultFrom}
          defaultTo={defaultTo}
          onClose={onClose}
        />
      )}
    </Modal>
  );
}

function CoverageForm({
  reservationId,
  guestId,
  current,
  insurers,
  defaultFrom,
  defaultTo,
  onClose,
}: {
  reservationId: number;
  guestId: number;
  current: GuestCoverage | null;
  insurers: { value: string; label: string }[];
  defaultFrom?: string;
  defaultTo?: string;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const client = useQueryClient();
  const [payer, setPayer] = useState(current?.payerId !== undefined ? String(current.payerId) : (insurers[0]?.value ?? ''));
  const [approvalNo, setApprovalNo] = useState(current?.approvalNo ?? '');
  const [from, setFrom] = useState(current?.dateFrom ?? defaultFrom ?? '');
  const [to, setTo] = useState(current?.dateTo ?? defaultTo ?? '');
  const valid = payer !== '' && from !== '' && to !== '' && from < to;

  const done = async () => {
    await client.invalidateQueries({ queryKey: queryKeys.prices });
    onClose();
  };
  const save = useMutation({
    mutationFn: () => saveCoverage(reservationId, guestId, { payerId: Number(payer), approvalNo: approvalNo.trim() || undefined, dateFrom: from, dateTo: to }),
    onSuccess: done,
  });
  const remove = useMutation({ mutationFn: () => removeCoverage(reservationId, guestId), onSuccess: done });
  const error = save.error ?? remove.error;

  return (
    <Stack>
      <NativeSelect label={t('price.coverage.insurerLabel')} data={insurers} value={payer} onChange={(e) => setPayer(e.currentTarget.value)} />
      <TextInput label={t('price.coverage.approvalNo')} value={approvalNo} maxLength={50} onChange={(e) => setApprovalNo(e.currentTarget.value)} />
      <Group grow align="flex-start">
        <TextInput label={t('price.coverage.from')} type="date" value={from} onChange={(e) => setFrom(e.currentTarget.value)} />
        <TextInput label={t('price.coverage.to')} type="date" value={to} onChange={(e) => setTo(e.currentTarget.value)} error={from && to && from >= to ? t('price.coverage.invalid') : undefined} />
      </Group>
      {error && <Alert color="red" data-testid="coverage-error">{errorText(t, error)}</Alert>}
      <Group justify="space-between">
        {current ? (
          <WriteAction>
            <Button variant="subtle" color="red" loading={remove.isPending} onClick={() => remove.mutate()}>{t('price.coverage.remove')}</Button>
          </WriteAction>
        ) : (
          <span />
        )}
        <Group>
          <Button variant="default" onClick={onClose}>{t('confirm.cancel')}</Button>
          <WriteAction>
            <Button disabled={!valid} loading={save.isPending} onClick={() => save.mutate()}>{t('price.coverage.save')}</Button>
          </WriteAction>
        </Group>
      </Group>
    </Stack>
  );
}

import { useTranslation } from 'react-i18next';
import { queryKeys } from '../../shared/api/queryKeys';
import {
  listDiscounts,
  listModifiers,
  listSeasons,
  listSurcharges,
  putDiscounts,
  putModifiers,
  putSeasons,
  putSurcharges,
  type Discount,
  type DiscountCmd,
  type Modifier,
  type ModifierCmd,
  type Season,
  type SeasonCmd,
  type Surcharge,
  type SurchargeCmd,
} from '../../shared/api/priceLists';
import { ListEditor, type Field } from './ListEditor';
import { enumOptions, useReferenceData } from './options';
import { ReferenceDataAlert } from './ReferenceDataAlert';
import { useDraftList } from './useDraftList';

interface SectionProps {
  priceListId: number;
  readOnly: boolean;
}

export function SeasonsEditor({ priceListId, readOnly }: SectionProps) {
  const { t } = useTranslation();
  const d = useDraftList<SeasonCmd, Season>({
    queryKey: queryKeys.priceList(priceListId, 'seasons'),
    load: () => listSeasons(priceListId),
    save: (items) => putSeasons(priceListId, items),
  });
  const fields: Field[] = [
    { key: 'code', label: t('priceAdmin.season.code'), kind: 'text' },
    { key: 'name', label: t('priceAdmin.season.name'), kind: 'text' },
    { key: 'dateFrom', label: t('priceAdmin.season.from'), kind: 'date' },
    { key: 'dateTo', label: t('priceAdmin.season.to'), kind: 'date' },
    { key: 'priority', label: t('priceAdmin.priority'), kind: 'number' },
  ];
  return (
    <ListEditor<SeasonCmd>
      testId="seasons"
      fields={fields}
      rows={d.rows}
      onChange={d.setRows}
      newRow={() => ({ code: '', name: '', dateFrom: '', dateTo: '' })}
      readOnly={readOnly}
      loading={d.loading}
      loadError={d.loadError}
      dirty={d.dirty}
      saving={d.saving}
      saved={d.saved}
      saveError={d.saveError}
      onSave={d.submit}
      onDiscard={d.discard}
      rowLabel={(r, i) => r.code || String(i + 1)}
    />
  );
}

export function ModifiersEditor({ priceListId, readOnly }: SectionProps) {
  const { t } = useTranslation();
  const ref = useReferenceData();
  const d = useDraftList<ModifierCmd, Modifier>({
    queryKey: queryKeys.priceList(priceListId, 'modifiers'),
    load: () => listModifiers(priceListId),
    save: (items) => putModifiers(priceListId, items),
  });
  const fields: Field[] = [
    { key: 'roomCategoryId', label: t('priceAdmin.modifier.category'), kind: 'select', optional: true, options: ref.categoryOptions },
    { key: 'personOrder', label: t('priceAdmin.modifier.personOrder'), kind: 'number' },
    { key: 'ageGroupCode', label: t('priceAdmin.modifier.ageGroup'), kind: 'select', optional: true, options: ref.ageGroupOptions },
    { key: 'bedType', label: t('priceAdmin.modifier.bedType'), kind: 'select', optional: true, options: enumOptions(t, 'bedType', ['REGULAR', 'EXTRA']) },
    { key: 'kind', label: t('priceAdmin.modifier.kind'), kind: 'select', options: enumOptions(t, 'modifierKind', ['FIXED_PRICE', 'PERCENT', 'AMOUNT']) },
    { key: 'value', label: t('priceAdmin.modifier.value'), kind: 'number' },
    { key: 'priority', label: t('priceAdmin.priority'), kind: 'number' },
  ];
  return (
    <>
      <ReferenceDataAlert reference={ref} />
      <ListEditor<ModifierCmd>
        testId="modifiers"
        fields={fields}
        rows={d.rows}
        onChange={d.setRows}
        newRow={() => ({ kind: 'PERCENT', value: 0 })}
        readOnly={readOnly}
        loading={d.loading}
        loadError={d.loadError}
        dirty={d.dirty}
        saving={d.saving}
        saved={d.saved}
        saveError={d.saveError}
        onSave={d.submit}
        onDiscard={d.discard}
        rowLabel={(_, i) => String(i + 1)}
      />
    </>
  );
}

export function SurchargesEditor({ priceListId, readOnly }: SectionProps) {
  const { t } = useTranslation();
  const d = useDraftList<SurchargeCmd, Surcharge>({
    queryKey: queryKeys.priceList(priceListId, 'surcharges'),
    load: () => listSurcharges(priceListId),
    save: (items) => putSurcharges(priceListId, items),
  });
  const fields: Field[] = [
    { key: 'code', label: t('priceAdmin.surcharge.code'), kind: 'text' },
    { key: 'type', label: t('priceAdmin.surcharge.type'), kind: 'select', options: enumOptions(t, 'surchargeType', ['EXTRA_BED', 'EARLY_CHECK_IN', 'LATE_CHECK_OUT']) },
    { key: 'amount', label: t('priceAdmin.surcharge.amount'), kind: 'number' },
    { key: 'amountKind', label: t('priceAdmin.surcharge.amountKind'), kind: 'select', options: enumOptions(t, 'amountKind', ['PER_NIGHT', 'PER_STAY', 'PERCENT']) },
    { key: 'vatRate', label: t('priceAdmin.vat'), kind: 'number' },
  ];
  return (
    <ListEditor<SurchargeCmd>
      testId="surcharges"
      fields={fields}
      rows={d.rows}
      onChange={d.setRows}
      newRow={() => ({ code: '', type: 'EXTRA_BED', amount: 0, amountKind: 'PER_NIGHT', vatRate: 0 })}
      readOnly={readOnly}
      loading={d.loading}
      loadError={d.loadError}
      dirty={d.dirty}
      saving={d.saving}
      saved={d.saved}
      saveError={d.saveError}
      onSave={d.submit}
      onDiscard={d.discard}
      rowLabel={(r, i) => r.code || String(i + 1)}
    />
  );
}

export function DiscountsEditor({ priceListId, readOnly }: SectionProps) {
  const { t } = useTranslation();
  const ref = useReferenceData();
  const d = useDraftList<DiscountCmd, Discount>({
    queryKey: queryKeys.priceList(priceListId, 'discounts'),
    load: () => listDiscounts(priceListId),
    save: (items) => putDiscounts(priceListId, items),
  });
  const fields: Field[] = [
    { key: 'code', label: t('priceAdmin.discount.code'), kind: 'text' },
    { key: 'type', label: t('priceAdmin.discount.type'), kind: 'select', options: enumOptions(t, 'discountType', ['LENGTH', 'EARLY_BOOKING', 'SENIOR', 'PROMO']) },
    { key: 'percent', label: t('priceAdmin.discount.percent'), kind: 'number' },
    { key: 'amount', label: t('priceAdmin.discount.amount'), kind: 'number' },
    { key: 'minNights', label: t('priceAdmin.discount.minNights'), kind: 'number' },
    { key: 'minDaysBefore', label: t('priceAdmin.discount.minDaysBefore'), kind: 'number' },
    { key: 'ageGroupCode', label: t('priceAdmin.modifier.ageGroup'), kind: 'select', optional: true, options: ref.ageGroupOptions },
    { key: 'promoCode', label: t('priceAdmin.discount.promoCode'), kind: 'text' },
    { key: 'validFrom', label: t('priceAdmin.discount.validFrom'), kind: 'date' },
    { key: 'validTo', label: t('priceAdmin.discount.validTo'), kind: 'date' },
    { key: 'appliesToFixedStay', label: t('priceAdmin.discount.fixedStay'), kind: 'bool' },
    { key: 'plainAccommodation', label: t('priceAdmin.discount.plain'), kind: 'bool' },
    { key: 'packageIds', label: t('priceAdmin.discount.packages'), kind: 'multi', options: ref.packageOptions },
    { key: 'priority', label: t('priceAdmin.priority'), kind: 'number' },
  ];
  return (
    <>
      <ReferenceDataAlert reference={ref} />
      <ListEditor<DiscountCmd>
        testId="discounts"
        fields={fields}
        rows={d.rows}
        onChange={d.setRows}
        newRow={() => ({ code: '', type: 'LENGTH', packageIds: [], plainAccommodation: true })}
        readOnly={readOnly}
        loading={d.loading}
        loadError={d.loadError}
        dirty={d.dirty}
        saving={d.saving}
        saved={d.saved}
        saveError={d.saveError}
        onSave={d.submit}
        onDiscard={d.discard}
        rowLabel={(r, i) => r.code || String(i + 1)}
      />
    </>
  );
}

import { Stack, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { queryKeys } from '../../shared/api/queryKeys';
import { listAgeGroups, putAgeGroups, type AgeGroup, type AgeGroupCmd } from '../../shared/api/priceLists';
import { ListEditor, type Field } from './ListEditor';
import { useDraftList } from './useDraftList';

/** Vekové skupiny (dieťa, senior…); skupina sa identifikuje kódom (zmena kódu = nová skupina, pôvodná sa zmaže). */
export function AgeGroupsTab() {
  const { t } = useTranslation();
  const d = useDraftList<AgeGroupCmd, AgeGroup>({
    queryKey: queryKeys.pricingAgeGroups,
    load: listAgeGroups,
    save: putAgeGroups,
  });
  const fields: Field[] = [
    { key: 'code', label: t('priceAdmin.ageGroups.code'), kind: 'text' },
    { key: 'name', label: t('priceAdmin.name'), kind: 'text' },
    { key: 'ageFrom', label: t('priceAdmin.ageGroups.from'), kind: 'number' },
    { key: 'ageTo', label: t('priceAdmin.ageGroups.to'), kind: 'number' },
  ];
  return (
    <Stack>
      <Text c="dimmed" size="sm">{t('priceAdmin.ageGroups.hint')}</Text>
      <ListEditor<AgeGroupCmd>
        testId="age-groups"
        fields={fields}
        rows={d.rows}
        onChange={d.setRows}
        newRow={() => ({ code: '', name: '', ageFrom: 0 })}
        readOnly={false}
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
    </Stack>
  );
}

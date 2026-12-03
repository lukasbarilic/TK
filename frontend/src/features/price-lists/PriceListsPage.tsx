import { Alert, Stack, Tabs, Title } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { usePermission } from '../auth';
import { useConnection } from '../../shared/offline';
import { AgeGroupsTab } from './AgeGroupsTab';
import { CoverageTab } from './CoverageTab';
import { PackagesTab } from './PackagesTab';
import { RoomCategoriesTab } from './RoomCategoriesTab';
import { PriceListsTab } from './PriceListsTab';

/** Správa cenotvorby pre Obchodné oddelenie (HLD-cenotvorba kap. 8). Obsah ostáva namontovaný aj pri výpadku spojenia (zápis vypína `WriteAction`), aby sa nestratil rozpracovaný formulár; prístup stráži `PRICE_LIST_EDIT` v routeri. */
export function PriceListsPage() {
  const { t } = useTranslation();
  const { canWrite } = useConnection();
  const canEditCategories = usePermission('ROOM_CATEGORY_EDIT');
  return (
    <Stack data-testid="price-lists-page">
      <Title order={2}>{t('priceAdmin.title')}</Title>
      {!canWrite && <Alert color="orange" data-testid="price-offline">{t('priceAdmin.offline')}</Alert>}
      <Tabs defaultValue="lists" keepMounted={false}>
        <Tabs.List>
          <Tabs.Tab value="lists">{t('priceAdmin.tabs.lists')}</Tabs.Tab>
          <Tabs.Tab value="packages">{t('priceAdmin.tabs.packages')}</Tabs.Tab>
          <Tabs.Tab value="coverage">{t('priceAdmin.tabs.coverage')}</Tabs.Tab>
          <Tabs.Tab value="ageGroups">{t('priceAdmin.tabs.ageGroups')}</Tabs.Tab>
          {canEditCategories && <Tabs.Tab value="categories">{t('priceAdmin.tabs.categories')}</Tabs.Tab>}
        </Tabs.List>
        <Tabs.Panel value="lists" pt="md"><PriceListsTab /></Tabs.Panel>
        <Tabs.Panel value="packages" pt="md"><PackagesTab /></Tabs.Panel>
        <Tabs.Panel value="coverage" pt="md"><CoverageTab /></Tabs.Panel>
        <Tabs.Panel value="ageGroups" pt="md"><AgeGroupsTab /></Tabs.Panel>
        {canEditCategories && <Tabs.Panel value="categories" pt="md"><RoomCategoriesTab /></Tabs.Panel>}
      </Tabs>
    </Stack>
  );
}

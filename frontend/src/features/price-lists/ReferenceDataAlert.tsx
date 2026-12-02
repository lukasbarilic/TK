import { Alert } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { ProblemAlert } from './ProblemAlert';
import type { useReferenceData } from './options';

/** Chyba načítania číselníkov, resp. upozornenie, že nie sú založené kategórie izieb. */
export function ReferenceDataAlert({ reference }: { reference: ReturnType<typeof useReferenceData> }) {
  const { t } = useTranslation();
  if (reference.error) return <ProblemAlert error={reference.error} testId="reference-error" />;
  if (reference.categoriesEmpty) return <Alert color="orange" data-testid="no-categories">{t('priceAdmin.noCategories')}</Alert>;
  return null;
}

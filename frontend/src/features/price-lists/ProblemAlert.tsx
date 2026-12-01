import { Alert, List, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { ApiError } from '../../shared/api/errors';
import { errorText } from '../../shared/api/errorText';

/**
 * Zrozumiteľná chyba zo servera: text podľa kódu a pod ním konkrétne problémy
 * (neúplné sadzby, prekrytie cenníkov, nesprávne polia). Texty problémov prichádzajú zo servera po slovensky.
 */
export function ProblemAlert({ error, testId = 'problem-alert' }: { error: unknown; testId?: string }) {
  const { t } = useTranslation();
  if (!error) return null;
  const details =
    error instanceof ApiError
      ? error.problems.length > 0
        ? error.problems
        : error.fieldViolations.length > 0
          ? error.fieldViolations.map((v) => v.message)
          : error.code === 'VALIDATION_FAILED' && error.detail
            ? [error.detail]
            : []
      : [];
  return (
    <Alert color="red" data-testid={testId}>
      <Text fw={600}>{errorText(t, error)}</Text>
      {details.length > 0 && (
        <List size="sm" mt={4}>
          {details.map((d) => (
            <List.Item key={d}>{d}</List.Item>
          ))}
        </List>
      )}
    </Alert>
  );
}

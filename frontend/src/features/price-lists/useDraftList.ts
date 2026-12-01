import { useMutation, useQuery, useQueryClient, type QueryKey } from '@tanstack/react-query';
import { useState } from 'react';

interface Options<C extends object, V extends C> {
  queryKey: QueryKey;
  load: () => Promise<V[]>;
  /** Uloží celý zoznam (`PUT`) a vráti uložený stav. */
  save: (items: C[]) => Promise<V[]>;
  enabled?: boolean;
}

/**
 * Rozpracovaný zoznam položiek jedného prvku cenníka: kým používateľ nič nezmení, ukazuje sa stav zo servera;
 * po úprave sa drží lokálna kópia, ktorú „Uložiť“ pošle celú (server zoznam nahradí).
 */
export function useDraftList<C extends object, V extends C>({ queryKey, load, save, enabled = true }: Options<C, V>) {
  const qc = useQueryClient();
  const query = useQuery({ queryKey, queryFn: load, enabled });
  const [draft, setDraft] = useState<C[] | null>(null);
  const [saved, setSaved] = useState(false);
  const mutation = useMutation({
    mutationFn: (items: C[]) => save(items),
    onSuccess: (result) => {
      qc.setQueryData(queryKey, result);
      setDraft(null);
      setSaved(true);
    },
  });
  const rows: C[] = draft ?? query.data ?? [];
  return {
    rows,
    setRows: (next: C[]) => {
      setDraft(next);
      setSaved(false);
      mutation.reset();
    },
    dirty: draft !== null,
    discard: () => {
      setDraft(null);
      mutation.reset();
    },
    loading: query.isPending && enabled,
    loadError: query.error,
    saving: mutation.isPending,
    saveError: mutation.error,
    saved,
    submit: () => mutation.mutate(rows),
  };
}

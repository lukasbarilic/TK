import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { connection } from '../../shared/offline';
import { renderWithProviders } from '../../shared/test/render';
import { server } from '../../shared/test/server';
import { PriceListsPage } from './PriceListsPage';

const LISTS = [
  { id: 1, name: 'Cenník 2026', validFrom: '2026-01-01', validTo: '2026-12-31', status: 'ACTIVE', version: 1 },
  { id: 2, name: 'Cenník 2027', validFrom: '2027-01-01', validTo: null, status: 'DRAFT', version: 1 },
];
const SEASONS = [
  { id: 10, code: 'LETO', name: 'Leto', dateFrom: '2027-01-01', dateTo: '2027-12-31', priority: 0 },
];
const RATES = [
  { id: 100, seasonId: 10, roomCategoryId: 5, packageId: null, occupancy: null, amount: 50, extraBedAmount: null, unit: 'PER_NIGHT', nights: null, vatRate: 5 },
];

const putBodies: Record<string, unknown> = {};

function mock() {
  server.use(
    http.get('/api/price-lists', () => HttpResponse.json(LISTS)),
    http.get('/api/price-lists/:id/seasons', () => HttpResponse.json(SEASONS)),
    http.get('/api/price-lists/:id/rates', () => HttpResponse.json(RATES)),
    http.get('/api/price-lists/:id/modifiers', () => HttpResponse.json([])),
    http.get('/api/price-lists/:id/surcharges', () => HttpResponse.json([])),
    http.get('/api/price-lists/:id/discounts', () =>
      HttpResponse.json([{ id: 7, code: 'DLHY', type: 'LENGTH', percent: 10, appliesToFixedStay: false, plainAccommodation: true, packageIds: [] }]),
    ),
    http.get('/api/catalog/room-categories', () => HttpResponse.json([{ id: 5, code: 'STD', name: 'Štandard', active: true }])),
    http.get('/api/packages', () => HttpResponse.json([{ id: 3, code: 'POLP', name: 'Polpenzia', kind: 'STANDARD', boardType: 'HB', active: true, proceduresPerDay: 0, version: 1 }])),
    http.get('/api/age-groups', () => HttpResponse.json([{ code: 'DIETA', name: 'Dieťa', ageFrom: 0, ageTo: 17 }])),
    http.put('/api/price-lists/:id/:part', async ({ request, params }) => {
      const body = (await request.json()) as { items: unknown[] };
      putBodies[String(params.part)] = body;
      return HttpResponse.json(params.part === 'rates' ? RATES : body.items);
    }),
  );
}

afterEach(() => {
  connection.reset('online');
  for (const k of Object.keys(putBodies)) delete putBodies[k];
});

describe('PriceListsPage', () => {
  it('zoznam ukazuje stav cenníkov a akcie podľa stavu', async () => {
    mock();
    renderWithProviders(<PriceListsPage />);
    const rows = await screen.findAllByTestId('price-list-row');
    expect(rows).toHaveLength(2);
    expect(within(rows[0]).getByText('Aktívny')).toBeInTheDocument();
    expect(within(rows[0]).queryByRole('button', { name: 'Aktivovať Cenník 2026' })).toBeNull();
    expect(within(rows[1]).getByRole('button', { name: 'Aktivovať Cenník 2027' })).toBeInTheDocument();
  });

  it('aktívny cenník je len na čítanie, úprava ide cez kópiu', async () => {
    mock();
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Otvoriť Cenník 2026' }));
    expect(await screen.findByTestId('read-only-notice')).toHaveTextContent('len na čítanie');
    expect(screen.getByLabelText('Názov')).toBeDisabled();
    const grid = await screen.findByTestId('rates-grid');
    await within(grid).findByLabelText('Cena – Štandard – Leto');
    expect(within(grid).getByLabelText('Cena – Štandard – Leto')).toBeDisabled();
    expect(screen.queryByRole('button', { name: 'Uložiť' })).toBeNull();
    expect(screen.queryByRole('button', { name: /Pridať/ })).toBeNull();
  });

  it('kópia vytvorí koncept, ktorý sa otvorí a dá sa upraviť', async () => {
    mock();
    let copied = false;
    server.use(
      http.post('/api/price-lists/:id/copy', ({ params }) => {
        copied = params.id === '1';
        return HttpResponse.json({ id: 3, name: 'Cenník 2026 (kópia)', validFrom: '2027-01-01', validTo: null, status: 'DRAFT', version: 1 }, { status: 201 });
      }),
    );
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Kópia Cenník 2026' }));
    await waitFor(() => expect(copied).toBe(true));
    expect(await screen.findByTestId('price-notice')).toHaveTextContent('Cenník 2026 (kópia)');
  });

  it('chyby aktivácie (neúplné sadzby, prekrytie) sa zobrazia zrozumiteľne', async () => {
    mock();
    server.use(
      http.post('/api/price-lists/2/activate', () =>
        HttpResponse.json(
          {
            status: 409,
            code: 'PRICE_LIST_INCOMPLETE',
            title: 'Cenník nemožno aktivovať',
            problems: ['Chýba nočná sadzba pre kategóriu 5 v sezóne LETO (obsadenosť 1 alebo bez obsadenosti).'],
          },
          { status: 409 },
        ),
      ),
    );
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Aktivovať Cenník 2027' }));
    await userEvent.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Aktivovať' }));
    const alert = await screen.findByTestId('action-error');
    expect(alert).toHaveTextContent('sadzby nie sú úplné');
    expect(alert).toHaveTextContent('Chýba nočná sadzba pre kategóriu 5 v sezóne LETO');
  });

  it('prekrytie s aktívnym cenníkom sa zobrazí s konkrétnym dôvodom', async () => {
    mock();
    server.use(
      http.post('/api/price-lists/2/activate', () =>
        HttpResponse.json(
          { status: 409, code: 'PRICE_LIST_OVERLAP', problems: ['Cenník sa prekrýva s aktívnym cenníkom „Cenník 2026“ (od 2026-01-01 do 2026-12-31).'] },
          { status: 409 },
        ),
      ),
    );
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Aktivovať Cenník 2027' }));
    await userEvent.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Aktivovať' }));
    const alert = await screen.findByTestId('action-error');
    expect(alert).toHaveTextContent('prekrýva s iným aktívnym cenníkom');
    expect(alert).toHaveTextContent('Cenník sa prekrýva s aktívnym cenníkom „Cenník 2026“');
  });

  it('úspešná aktivácia obnoví zoznam a ohlási výsledok', async () => {
    mock();
    server.use(
      http.post('/api/price-lists/2/activate', () => HttpResponse.json({ ...LISTS[1], status: 'ACTIVE', version: 2 })),
    );
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Aktivovať Cenník 2027' }));
    await userEvent.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Aktivovať' }));
    expect(await screen.findByTestId('price-notice')).toHaveTextContent('Cenník „Cenník 2027“ je aktívny.');
  });

  it('nový riadok bez ceny sa neuloží a ukáže chybu; po doplnení ceny sa uloží', async () => {
    mock();
    let stored = [...RATES] as unknown[];
    server.use(
      http.get('/api/price-lists/:id/rates', () => HttpResponse.json(stored)),
      http.put('/api/price-lists/:id/rates', async ({ request }) => {
        const body = (await request.json()) as { items: unknown[] };
        putBodies.rates = body;
        stored = body.items.map((it, i) => ({ ...(it as object), id: 200 + i }));
        return HttpResponse.json(stored);
      }),
    );
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Otvoriť Cenník 2027' }));
    await userEvent.click(await screen.findByRole('button', { name: /Pridať kategóriu/ }));
    await userEvent.selectOptions(screen.getByLabelText('Kategória 2'), '5');
    await userEvent.selectOptions(screen.getByLabelText('Balík 2'), '3');
    const grid = within(screen.getByTestId('rates-grid'));
    await userEvent.click(grid.getByRole('button', { name: 'Uložiť' }));
    expect(await grid.findByTestId('rates-row-error')).toHaveTextContent('Vyplňte kategóriu a cenu');
    expect(putBodies.rates).toBeUndefined();
    expect(grid.queryByTestId('rates-saved')).toBeNull();
    await userEvent.type(screen.getByLabelText('Cena – Štandard / Polpenzia – Leto'), '80');
    await userEvent.click(grid.getByRole('button', { name: 'Uložiť' }));
    expect(await grid.findByTestId('rates-saved')).toBeInTheDocument();
    expect(grid.queryByTestId('rates-row-error')).toBeNull();
    expect(await grid.findAllByTestId('rates-row')).toHaveLength(2);
  });

  it('riadok bez kategórie ukáže chybu a „Uložené“ sa nezobrazí', async () => {
    mock();
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Otvoriť Cenník 2027' }));
    await userEvent.click(await screen.findByRole('button', { name: /Pridať kategóriu/ }));
    await userEvent.type(screen.getByLabelText('Cena – ? – Leto'), '80');
    const grid = within(screen.getByTestId('rates-grid'));
    await userEvent.click(grid.getByRole('button', { name: 'Uložiť' }));
    expect(await grid.findByTestId('rates-row-error')).toBeInTheDocument();
    expect(grid.queryByTestId('rates-saved')).toBeNull();
    expect(putBodies.rates).toBeUndefined();
  });

  it('cenník bez sezón nedovolí pridať riadok', async () => {
    mock();
    server.use(http.get('/api/price-lists/:id/seasons', () => HttpResponse.json([])));
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Otvoriť Cenník 2027' }));
    expect(await screen.findByRole('button', { name: /Pridať kategóriu/ })).toBeDisabled();
    expect(screen.getByTestId('rates-grid')).toHaveTextContent('Najprv zadajte sezóny');
  });

  it('úprava sadzby v koncepte pošle celý zoznam sadzieb', async () => {
    mock();
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Otvoriť Cenník 2027' }));
    const cell = await screen.findByLabelText('Cena – Štandard – Leto');
    await userEvent.clear(cell);
    await userEvent.type(cell, '65');
    await userEvent.type(screen.getByLabelText('Prístelka – Štandard – Leto'), '20');
    await userEvent.click(within(screen.getByTestId('rates-grid')).getByRole('button', { name: 'Uložiť' }));
    expect(await screen.findByTestId('rates-saved')).toBeInTheDocument();
    expect(putBodies.rates).toEqual({
      items: [{ id: 100, seasonId: 10, roomCategoryId: 5, packageId: null, occupancy: null, amount: 65, extraBedAmount: 20, unit: 'PER_NIGHT', nights: null, vatRate: 5 }],
    });
  });

  it('zľava sa viaže na vybrané balíky', async () => {
    mock();
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Otvoriť Cenník 2027' }));
    await userEvent.click(await screen.findByRole('tab', { name: 'Zľavy' }));
    await userEvent.click(await screen.findByLabelText('Polpenzia – DLHY'));
    await userEvent.click(within(screen.getByTestId('discounts')).getByRole('button', { name: 'Uložiť' }));
    expect(await screen.findByTestId('discounts-saved')).toBeInTheDocument();
    expect(putBodies.discounts).toMatchObject({ items: [{ id: 7, code: 'DLHY', packageIds: [3] }] });
  });

  it('chyba pri ukladaní sadzieb ukáže dôvod zo servera', async () => {
    mock();
    server.use(
      http.put('/api/price-lists/2/rates', () =>
        HttpResponse.json({ status: 409, code: 'PRICE_LIST_NOT_EDITABLE' }, { status: 409 }),
      ),
    );
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Otvoriť Cenník 2027' }));
    const cell = await screen.findByLabelText('Cena – Štandard – Leto');
    await userEvent.type(cell, '1');
    await userEvent.click(within(screen.getByTestId('rates-grid')).getByRole('button', { name: 'Uložiť' }));
    expect(await screen.findByTestId('rates-error')).toHaveTextContent('Vytvorte jeho kópiu');
  });

  it('balíky: zoznam a služby balíka s DPH', async () => {
    mock();
    server.use(
      http.get('/api/packages/3/items', () =>
        HttpResponse.json([{ id: 1, serviceCode: 'STRAVA', name: 'Polpenzia', part: 'FOOD', allocatedAmount: 20, vatRate: 5, unit: 'PER_PERSON', frequency: 'PER_NIGHT', quantity: 1 }]),
      ),
    );
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('tab', { name: 'Balíky' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Upraviť Polpenzia' }));
    expect(await screen.findByLabelText('DPH % – STRAVA')).toHaveValue('5');
    expect(screen.getByLabelText('Suma s DPH – STRAVA')).toHaveValue('20');
  });

  it('úhrady platiteľa a vekové skupiny sa načítajú', async () => {
    mock();
    server.use(
      http.get('/api/catalog/payers', () => HttpResponse.json([{ id: 9, code: 'POIST', name: 'Poisťovňa Ukážková', type: 'INSURER', active: true }])),
      http.get('/api/payers/9/coverage', () =>
        HttpResponse.json([{ id: 1, packageId: 3, roomCategoryId: 5, validFrom: '2027-01-01', validTo: null, amountPerNight: 40 }]),
      ),
    );
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('tab', { name: 'Úhrady platiteľov' }));
    expect(await screen.findByLabelText('Hradí za noc – 1')).toHaveValue('40');
    await userEvent.click(screen.getByRole('tab', { name: 'Vekové skupiny' }));
    expect(await screen.findByLabelText('Vek do – DIETA')).toHaveValue('17');
  });

  it('offline ukáže upozornenie, obsah ostane a zápis je vypnutý', async () => {
    mock();
    renderWithProviders(<PriceListsPage />);
    await screen.findAllByTestId('price-list-row');
    for (const state of ['checking', 'offline'] as const) {
      act(() => connection.reset(state));
      expect(await screen.findByTestId('price-offline')).toBeInTheDocument();
      expect(screen.getAllByTestId('price-list-row')).toHaveLength(2);
      expect(screen.getByRole('button', { name: 'Aktivovať Cenník 2027' })).toBeDisabled();
    }
  });

  it('rozpracované hodnoty a záložka prežijú online → checking → online', async () => {
    mock();
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Otvoriť Cenník 2027' }));
    const cell = await screen.findByLabelText('Cena – Štandard – Leto');
    await userEvent.clear(cell);
    await userEvent.type(cell, '77');
    act(() => connection.reset('checking'));
    expect(await screen.findByTestId('price-offline')).toBeInTheDocument();
    expect(screen.getByLabelText('Cena – Štandard – Leto')).toHaveValue('77');
    act(() => connection.reset('online'));
    await waitFor(() => expect(screen.queryByTestId('price-offline')).toBeNull());
    expect(screen.getByLabelText('Cena – Štandard – Leto')).toHaveValue('77');

    await userEvent.click(screen.getByRole('tab', { name: 'Balíky' }));
    act(() => connection.reset('checking'));
    act(() => connection.reset('online'));
    expect(screen.getByRole('tab', { name: 'Balíky' })).toHaveAttribute('aria-selected', 'true');
  });

  it('pri 403 na kategóriách izieb sa zobrazí chyba, nie ticho prázdny výber', async () => {
    mock();
    server.use(http.get('/api/catalog/room-categories', () => HttpResponse.json({ status: 403 }, { status: 403 })));
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Otvoriť Cenník 2027' }));
    const grid = await screen.findByTestId('rates-grid');
    expect(await within(grid).findByTestId('reference-error')).toBeInTheDocument();
    expect(within(grid).queryByTestId('no-categories')).toBeNull();
  });

  it('prázdny zoznam kategórií upozorní, že ich treba najprv založiť', async () => {
    mock();
    server.use(http.get('/api/catalog/room-categories', () => HttpResponse.json([])));
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('button', { name: 'Otvoriť Cenník 2027' }));
    const grid = await screen.findByTestId('rates-grid');
    expect(await within(grid).findByTestId('no-categories')).toHaveTextContent('Najprv ich založte');
    expect(within(grid).queryByTestId('reference-error')).toBeNull();
  });
});

import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient } from '@tanstack/react-query';
import { http, HttpResponse } from 'msw';
import { connection } from '../../shared/offline';
import { mockApi } from '../../shared/test/handlers';
import { renderWithProviders } from '../../shared/test/render';
import { server } from '../../shared/test/server';
import { PriceListsPage } from './PriceListsPage';
import { RoomCategoriesTab } from './RoomCategoriesTab';

const sales = {
  id: 9,
  username: 'obchod',
  displayName: 'Obchodné oddelenie',
  roles: [{ code: 'SALES' }],
  permissions: [{ code: 'PRICE_LIST_EDIT' }, { code: 'ROOM_CATEGORY_EDIT' }],
};

let categories: Record<string, unknown>[];
let posted: unknown;
let patched: unknown;

beforeEach(() => {
  categories = [
    { id: 5, centreId: 1, baseCategoryId: 2, code: 'STD', name: 'Štandard', bedCount: 2, active: true, version: 0 },
    { id: 6, centreId: 1, baseCategoryId: 2, code: 'OLD', name: 'Stará', bedCount: 3, active: false, version: 4 },
  ];
  posted = undefined;
  patched = undefined;
  server.use(
    http.get('/api/catalog/room-categories', () => HttpResponse.json(categories)),
    http.get('/api/catalog/base-categories', () => HttpResponse.json([{ id: 2, name: 'Jednolôžková základná' }])),
    http.post('/api/catalog/room-categories', async ({ request }) => {
      posted = await request.json();
      const created = { id: 7, version: 0, active: true, ...(posted as object) };
      categories = [...categories, created];
      return HttpResponse.json(created, { status: 201 });
    }),
    http.patch('/api/catalog/room-categories/:id', async ({ request, params }) => {
      patched = { id: params.id, ...((await request.json()) as object) };
      categories = categories.map((c) => (String(c.id) === params.id ? { ...c, ...(patched as object), version: 5 } : c));
      return HttpResponse.json(categories.find((c) => String(c.id) === params.id));
    }),
  );
});

afterEach(() => connection.reset('online'));

describe('RoomCategoriesTab', () => {
  it('ukáže aktívne aj neaktívne kategórie', async () => {
    renderWithProviders(<RoomCategoriesTab />);
    const rows = await screen.findAllByTestId('category-row');
    expect(rows).toHaveLength(2);
    expect(within(rows[0]).getByText('Aktívna')).toBeInTheDocument();
    expect(within(rows[1]).getByText('Neaktívna')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Zmazať|Odstrániť/ })).toBeNull();
  });

  it('založí kategóriu a po uložení sa zoznam načíta znova', async () => {
    renderWithProviders(<RoomCategoriesTab />);
    await userEvent.click(await screen.findByRole('button', { name: /Nová kategória/ }));
    await screen.findByTestId('category-form');
    await userEvent.selectOptions(await screen.findByLabelText('Základná kategória'), 'Jednolôžková základná');
    await userEvent.type(screen.getByLabelText(/^Kód/), 'NOVA_1');
    await userEvent.type(screen.getByLabelText('Názov'), 'Nová kategória izieb');
    await userEvent.click(screen.getByRole('button', { name: 'Založiť' }));
    await waitFor(() => expect(posted).toEqual({ centreId: 1, baseCategoryId: 2, code: 'NOVA_1', name: 'Nová kategória izieb', bedCount: 1 }));
    expect(await screen.findByText('Nová kategória izieb')).toBeInTheDocument();
    expect(screen.getAllByTestId('category-row')).toHaveLength(3);
  });

  it('neplatný kód sa nepošle na server', async () => {
    renderWithProviders(<RoomCategoriesTab />);
    await userEvent.click(await screen.findByRole('button', { name: /Nová kategória/ }));
    await screen.findByTestId('category-form');
    await userEvent.type(await screen.findByLabelText(/^Kód/), 'mala písmená');
    await userEvent.type(screen.getByLabelText('Názov'), 'X');
    await userEvent.click(screen.getByRole('button', { name: 'Založiť' }));
    expect(posted).toBeUndefined();
    expect((await screen.findAllByText(/Veľké písmená A-Z/)).length).toBeGreaterThan(1);
  });

  it('duplicitný kód ukáže zrozumiteľnú chybu 409', async () => {
    server.use(
      http.post('/api/catalog/room-categories', () =>
        HttpResponse.json({ status: 409, code: 'ROOM_CATEGORY_CODE_DUPLICATE', detail: 'duplicita' }, { status: 409 }),
      ),
    );
    renderWithProviders(<RoomCategoriesTab />);
    await userEvent.click(await screen.findByRole('button', { name: /Nová kategória/ }));
    await userEvent.selectOptions(await screen.findByLabelText('Základná kategória'), 'Jednolôžková základná');
    await userEvent.type(screen.getByLabelText(/^Kód/), 'STD');
    await userEvent.type(screen.getByLabelText('Názov'), 'Duplicita');
    await userEvent.click(screen.getByRole('button', { name: 'Založiť' }));
    expect(await screen.findByTestId('category-error')).toHaveTextContent('už existuje');
  });

  it('deaktivuje a znovu aktivuje kategóriu so zachovaním verzie', async () => {
    renderWithProviders(<RoomCategoriesTab />);
    await userEvent.click(await screen.findByRole('button', { name: 'Deaktivovať Štandard' }));
    await waitFor(() => expect(patched).toEqual({ id: '5', active: false, version: 0 }));
    await userEvent.click(await screen.findByRole('button', { name: 'Aktivovať Stará' }));
    await waitFor(() => expect(patched).toEqual({ id: '6', active: true, version: 4 }));
  });

  it('úprava pošle názov, kód a počet lôžok', async () => {
    renderWithProviders(<RoomCategoriesTab />);
    await userEvent.click(await screen.findByRole('button', { name: 'Upraviť Štandard' }));
    const name = await screen.findByLabelText('Názov');
    await userEvent.clear(name);
    await userEvent.type(name, 'Štandard plus');
    await userEvent.click(screen.getByRole('button', { name: 'Uložiť' }));
    await waitFor(() => expect(patched).toEqual({ id: '5', code: 'STD', name: 'Štandard plus', bedCount: 2, version: 0 }));
  });

  it('po založení sa kategória hneď ponúkne v ostatných zoznamoch (invalidácia query)', async () => {
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const spy = vi.spyOn(client, 'invalidateQueries');
    renderWithProviders(<RoomCategoriesTab />, client);
    await userEvent.click(await screen.findByRole('button', { name: /Nová kategória/ }));
    await userEvent.selectOptions(await screen.findByLabelText('Základná kategória'), 'Jednolôžková základná');
    await userEvent.type(screen.getByLabelText(/^Kód/), 'NOVA_2');
    await userEvent.type(screen.getByLabelText('Názov'), 'Druhá');
    await userEvent.click(screen.getByRole('button', { name: 'Založiť' }));
    await waitFor(() => expect(spy).toHaveBeenCalledWith({ queryKey: ['pricing', 'room-categories'] }));
  });

  it('záložka je v cenotvorbe viditeľná len s ROOM_CATEGORY_EDIT', async () => {
    mockApi({ ...sales, permissions: [{ code: 'PRICE_LIST_EDIT' }] });
    server.use(http.get('/api/price-lists', () => HttpResponse.json([])));
    const { unmount } = renderWithProviders(<PriceListsPage />);
    await screen.findByRole('tab', { name: 'Cenníky' });
    await new Promise((r) => setTimeout(r, 50));
    expect(screen.queryByRole('tab', { name: 'Kategórie izieb' })).toBeNull();
    unmount();

    mockApi(sales);
    renderWithProviders(<PriceListsPage />);
    await userEvent.click(await screen.findByRole('tab', { name: 'Kategórie izieb' }));
    expect(await screen.findByTestId('room-categories-tab')).toBeInTheDocument();
  });
});

import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { renderWithProviders } from '../../shared/test/render';
import { server } from '../../shared/test/server';
import { useReferenceData } from './options';

function Probe() {
  const ref = useReferenceData();
  return (
    <ul>
      {ref.categoryOptions.map((o) => (
        <li key={o.value} data-testid="opt" data-disabled={String(o.disabled === true)}>{o.label}</li>
      ))}
      <li data-testid="active">{ref.activeCategoryOptions.map((o) => o.label).join('|')}</li>
      <li data-testid="empty">{String(ref.categoriesEmpty)}</li>
    </ul>
  );
}

describe('useReferenceData – kategórie izieb', () => {
  it('neaktívnu kategóriu zobrazí s označením, ale neponúkne ju pre nové sadzby', async () => {
    server.use(
      http.get('/api/catalog/room-categories', () =>
        HttpResponse.json([
          { id: 5, code: 'STD', name: 'Štandard', active: true },
          { id: 6, code: 'OLD', name: 'Stará', active: false },
        ]),
      ),
      http.get('/api/packages', () => HttpResponse.json([])),
      http.get('/api/age-groups', () => HttpResponse.json([])),
    );
    renderWithProviders(<Probe />);
    const opts = await screen.findAllByTestId('opt');
    expect(opts[0]).toHaveTextContent('Štandard');
    expect(opts[0]).toHaveAttribute('data-disabled', 'false');
    expect(opts[1]).toHaveTextContent('Stará (neaktívna)');
    expect(opts[1]).toHaveAttribute('data-disabled', 'true');
    expect(screen.getByTestId('active')).toHaveTextContent(/^Štandard$/);
    expect(screen.getByTestId('empty')).toHaveTextContent('false');
  });
});

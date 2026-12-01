import { homePath, visibleMenu } from './menu';
import { admin, receptionist } from '../shared/test/handlers';
import type { Me } from '../features/auth';

const sales: Me = {
  id: 4, username: 'obchod.demo', displayName: 'Obchod Ukážkový', mustChangePassword: false,
  roles: [{ code: 'SALES', name: 'Obchodné oddelenie' }],
  permissions: [{ code: 'PRICE_VIEW' }, { code: 'PRICE_LIST_EDIT' }],
};

describe('menu pre Obchodné oddelenie', () => {
  it('ukazuje len cenotvorbu a po prihlásení vedie na ňu', () => {
    expect(visibleMenu(sales).map((m) => m.path)).toEqual(['/pricing']);
    expect(homePath(sales)).toBe('/pricing');
  });

  it('recepčná cenotvorbu v menu nemá', () => {
    expect(visibleMenu(receptionist).some((m) => m.path === '/pricing')).toBe(false);
  });

  it('administrátor cenotvorbu má (PRICE_LIST_EDIT) a domov ostáva Používatelia', () => {
    const a: Me = { ...admin, permissions: [...(admin.permissions ?? []), { code: 'PRICE_LIST_EDIT' }] };
    expect(visibleMenu(a).some((m) => m.path === '/pricing')).toBe(true);
    expect(homePath(a)).toBe('/admin/users');
  });
});

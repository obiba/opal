import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Router } from 'vue-router';

const authStore = {
  isAdministrator: false,
  isAuditor: false,
  isDatashieldAdministrator: false,
  isDatashieldUser: false,
  checkIsAdministrator: vi.fn(),
};

vi.mock('#q-app', () => ({ defineRouter: (fn: unknown) => fn }));
vi.mock('src/stores/auth', () => ({ useAuthStore: () => authStore }));
vi.mock('./routes', () => ({ default: [{ path: '/:any(.*)*', component: {} }] }));

import createAppRouter from './index';

type Rights = Partial<Omit<typeof authStore, 'checkIsAdministrator'>>;

// the path reached when it is the very first navigation, the rights being known only once the server has answered
async function firstNavigation(path: string, rights: Rights) {
  authStore.checkIsAdministrator.mockImplementation(async () => {
    await Promise.resolve();
    Object.assign(authStore, rights);
  });
  vi.stubEnv('QUASAR_SERVER', 'true'); // memory history, there is no window here
  const router = (createAppRouter as unknown as () => Router)();
  await router.push(path);
  return router.currentRoute.value.path;
}

describe('administration pages guard', () => {
  beforeEach(() => {
    Object.assign(authStore, {
      isAdministrator: false,
      isAuditor: false,
      isDatashieldAdministrator: false,
      isDatashieldUser: false,
    });
  });

  it('sends regular users home', async () => {
    expect(await firstNavigation('/admin/datashield', {})).toBe('/');
  });

  it('lets DataSHIELD administrators in their page only', async () => {
    expect(await firstNavigation('/admin/datashield', { isDatashieldAdministrator: true })).toBe('/admin/datashield');
    expect(await firstNavigation('/admin/users', { isDatashieldAdministrator: true })).toBe('/');
  });

  it('lets DataSHIELD users in the DataSHIELD page only', async () => {
    expect(await firstNavigation('/admin/datashield', { isDatashieldUser: true })).toBe('/admin/datashield');
    expect(await firstNavigation('/admin/users', { isDatashieldUser: true })).toBe('/');
  });

  it('lets administrators and auditors in', async () => {
    expect(await firstNavigation('/admin/users', { isAdministrator: true })).toBe('/admin/users');
    Object.assign(authStore, { isAdministrator: false });
    expect(await firstNavigation('/admin/users', { isAuditor: true })).toBe('/admin/users');
  });
});

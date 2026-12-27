import { defineRouter } from '#q-app';
import { createMemoryHistory, createRouter, createWebHashHistory, createWebHistory } from 'vue-router';

import routes from './routes';
import { useAuthStore } from 'src/stores/auth';

/*
 * If not building with SSR mode, you can
 * directly export the Router instantiation;
 *
 * The function below can be async too; either use
 * async/await or return a Promise which resolves
 * with the Router instance.
 */

export default defineRouter(function (/* { store, ssrContext } */) {
  const createHistory = import.meta.env.QUASAR_SERVER
    ? createMemoryHistory
    : import.meta.env.QUASAR_VUE_ROUTER_MODE === 'history'
      ? createWebHistory
      : createWebHashHistory;

  const Router = createRouter({
    scrollBehavior: () => ({ left: 0, top: 0 }),
    routes,

    // Leave this as is and make changes in quasar.conf.js instead!
    // quasar.conf.js -> build -> vueRouterMode
    // quasar.conf.js -> build -> publicPath
    history: createHistory(import.meta.env.QUASAR_VUE_ROUTER_BASE),
  });

  // registered here and not in a layout, so that it also applies to the first navigation (page reload, direct link)
  Router.beforeEach(async (to) => {
    if (!to.path.startsWith('/admin')) return true;
    const authStore = useAuthStore();
    await authStore.checkIsAdministrator();
    const isDatashieldPath = to.path === '/admin' || to.path.startsWith('/admin/datashield');
    return (
      authStore.isAdministrator ||
      authStore.isAuditor ||
      ((authStore.isDatashieldAdministrator || authStore.isDatashieldUser) && isDatashieldPath) ||
      '/'
    );
  });

  return Router;
});

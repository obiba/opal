import { defineStore } from 'pinia';
import { api, encodePath } from 'src/boot/api';
import type { BookmarkDto, SubjectProfileDto, AuthProviderDto } from 'src/models/Opal';

export const useAuthStore = defineStore('auth', () => {
  const sid = ref('');
  const version = ref('');
  const profile = ref<SubjectProfileDto>({} as SubjectProfileDto);
  const bookmarks = ref<BookmarkDto[]>([]);
  const isAdministrator = ref(false);
  const isAuditor = ref(false);
  const isDatashieldAdministrator = ref(false);
  // can read the DataSHIELD profiles and their methods
  const isDatashieldUser = ref(false);
  // can read everything about DataSHIELD: options, packages, quotas, permissions
  const canReadDatashieldAdministration = computed(
    () => isAdministrator.value || isAuditor.value || isDatashieldAdministrator.value,
  );
  const reAuthRequired = ref(false);

  const otpMessage = computed(
    () => profile.value && profile.value.realm?.startsWith('opal-') && !profile.value.otpEnabled,
  );

  function reset() {
    sid.value = '';
    version.value = '';
    profile.value = {} as SubjectProfileDto;
  }

  const isAuthenticated = computed(() => {
    return profile.value.principal !== undefined;
  });

  async function checkIsAdministrator() {
    return Promise.all([
      api
        .options('/system/subject-profiles')
        .then((response) => {
          const headers = response.headers['allow'] || '';
          isAdministrator.value = headers.includes('DELETE');
          isAuditor.value = headers.includes('GET') && !isAdministrator.value;
        })
        .catch(() => {
          isAdministrator.value = false;
          isAuditor.value = false;
        }),
      api
        .options('/datashield/profiles')
        .then((response) => {
          const headers = response.headers['allow'] || '';
          isDatashieldAdministrator.value = headers.includes('POST');
          isDatashieldUser.value = headers.includes('GET');
        })
        .catch(() => {
          isDatashieldAdministrator.value = false;
          isDatashieldUser.value = false;
        }),
    ]);
  }

  async function signin(username: string, password: string, authMethod: string, token: string) {
    const params = new URLSearchParams();
    params.append('username', username);
    params.append('password', password);
    sid.value = '';
    version.value = '';
    const headers: Record<string, string> = {};
    if (authMethod && token) {
      headers[authMethod] = token;
    }
    return api.post('/auth/sessions', params, { headers }).then((response) => {
      if (response.status === 201) {
        const sessionUrl = response.headers['location'];
        sid.value = sessionUrl.split('/').pop();
        version.value = response.headers['x-opal-version'];
      }
      return response;
    });
  }

  async function signout() {
    return api.delete('/auth/session/_current').then((response) => {
      sid.value = '';
      version.value = '';
      profile.value = {} as SubjectProfileDto;
      return response;
    });
  }

  async function userProfile() {
    return api.get('/system/subject-profile/_current').then((response) => {
      if (response.status === 200) {
        version.value = response.headers['x-opal-version'];
        profile.value = response.data;
      }
      return response;
    });
  }

  function isBookmarked(resource: string) {
    return bookmarks.value.find((b) => b.resource === resource) !== undefined;
  }

  async function toggleBookmark(resource: string) {
    if (isBookmarked(resource)) {
      return api.delete('/system/subject-profile/_current/bookmark' + encodePath(resource)).then(() => {
        return loadBookmarks();
      });
    } else {
      return api.post('/system/subject-profile/_current/bookmarks', {}, { params: { resource } }).then(() => {
        return loadBookmarks();
      });
    }
  }

  async function loadBookmarks() {
    return api.get('/system/subject-profile/_current/bookmarks').then((response) => {
      bookmarks.value = response.data;
      return response.data;
    });
  }

  async function getProviders(): Promise<AuthProviderDto[]> {
    return api.get('/auth/providers').then((response) => {
      return response.data;
    });
  }

  return {
    sid,
    version,
    profile,
    isAuthenticated,
    bookmarks,
    isAdministrator,
    isAuditor,
    isDatashieldAdministrator,
    isDatashieldUser,
    canReadDatashieldAdministration,
    otpMessage,
    reAuthRequired,
    signin,
    signout,
    userProfile,
    isBookmarked,
    loadBookmarks,
    toggleBookmark,
    getProviders,
    reset,
    checkIsAdministrator,
  };
});

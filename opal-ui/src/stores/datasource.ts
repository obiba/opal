import { defineStore } from 'pinia';
import { api, baseUrl, u } from 'src/boot/api';
import type {
  DatasourceDto,
  TableDto,
  ViewDto,
  VariableDto,
  AttributeDto,
  ResourceViewDto,
  ValueSetsDto,
  ValueSetsDto_ValueDto,
} from 'src/models/Magma';
import { Perms } from 'src/utils/authz';
import { splitRef } from 'src/utils/magma';
import { notifyError } from 'src/utils/notify';
import type { AttributesBundle } from 'src/components/models';
import type { QueryResultDto } from 'src/models/Search';
import type {
  ScheduleDto,
  TableIndexStatusDto,
  VcsCommitInfoDto,
  VcsCommitInfosDto,
  VcsTagInfosDto,
} from 'src/models/Opal';

interface DatasourcePerms {
  datasource: Perms | undefined;
  datasourcePermissions: Perms | undefined;
  datasourceSql: Perms | undefined;
  tables: Perms | undefined;
  table: Perms | undefined;
  tablePermissions: Perms | undefined;
  tableValueSets: Perms | undefined;
  tableIndex: Perms | undefined;
  viewXml: Perms | undefined;
  // whether the user can see the values of every source of the current view, which changing its scripts requires
  viewSourceValues: boolean | undefined;
  variables: Perms | undefined;
  variable: Perms | undefined;
  variableSummary: Perms | undefined;
  variablePermissions: Perms | undefined;
}

export const useDatasourceStore = defineStore('datasource', () => {
  const datasource = ref({} as DatasourceDto); // current datasource
  const tables = ref([] as TableDto[]); // current datasource tables
  const table = ref({} as TableDto); // current table
  const view = ref({} as ViewDto); // current view
  const tableCountsLoading = ref(false); // current table counts are being computed
  const tablesCountsLoading = ref(false); // current datasource tables counts are being computed
  const tableIndex = ref({} as TableIndexStatusDto); // current table index
  const variables = ref([] as VariableDto[]); // current table variables
  const variable = ref({} as VariableDto); // current variable
  const perms = ref({} as DatasourcePerms);

  const variableAttributesBundles = computed(() => {
    if (!variable.value?.attributes) return [];
    // bundle attributes by namespace and name into a AttributesBundle array
    const bundles = variable.value.attributes.reduce((acc: AttributesBundle[], attr) => {
      const id = attr.namespace ? `${attr.namespace}::${attr.name}` : attr.name;
      const index = acc.findIndex((bundle) => bundle.id === id);
      if (index === -1) {
        acc.push({
          id,
          attributes: [attr],
        } as AttributesBundle);
      } else {
        acc[index]?.attributes.push(attr);
      }
      return acc;
    }, []);
    return bundles;
  });

  const tableHasDependents = computed(() => !!table.value.dependents?.length || !!table.value.hiddenDependents);

  function reset() {
    datasource.value = {} as DatasourceDto;
    tables.value = [];
    table.value = {} as TableDto;
    view.value = {} as ViewDto;
    tableIndex.value = {} as TableIndexStatusDto;
    variables.value = [];
    variable.value = {} as VariableDto;
    perms.value = {} as DatasourcePerms;
  }

  // Initializers
  async function initDatasourceTables(dsName: string) {
    if (datasource.value?.name !== dsName) {
      return loadDatasource(dsName).then(() => loadTables());
    } else {
      return loadDatasourcePermissions(dsName).then(() => loadTables());
    }
  }

  async function initDatasourceTable(dsName: string, tName: string) {
    if (datasource.value?.name !== dsName || !tables.value) {
      return initDatasourceTables(dsName).then(() => {
        if (table.value?.name !== tName) {
          return loadTable(tName).then(() => Promise.resolve());
        } else {
          return loadTableDependents(tName);
        }
      });
    } else if (table.value?.name !== tName) {
      return loadTable(tName);
    } else {
      return loadTableDependents(tName);
    }
  }

  async function initDatasourceTableVariables(dsName: string, tName: string) {
    if (datasource.value?.name !== dsName) {
      return initDatasourceTable(dsName, tName);
    } else if (table.value?.name !== tName) {
      return loadTable(tName);
    } else if (variables.value.length === 0) {
      return loadTableVariables();
    } else {
      return Promise.resolve();
    }
  }

  async function initDatasourceTableVariable(dsName: string, tName: string, vName: string) {
    if (datasource.value?.name !== dsName || table.value?.name !== tName) {
      return initDatasourceTable(dsName, tName).then(() => loadTableVariable(vName));
    } else {
      return loadTableVariable(vName);
    }
  }

  // Loaders
  async function loadDatasource(name: string) {
    datasource.value = {} as DatasourceDto;
    perms.value.datasource = undefined;
    return api.get(u`/datasource/${name}`).then((response) => {
      perms.value.datasource = new Perms(response);
      datasource.value = response.data;
      return loadDatasourcePermissions(name);
    });
  }

  async function loadDatasourcePermissions(name: string) {
    return Promise.all([
      api.options(u`/project/${name}/permissions/datasource`),
      // FIXME: OPTIONS not working for datasource SQL endpoint
      api.options(u`/datasource/${name}/_sql`),
    ]).then(([datasourcePermissions, datasourceSql]) => {
      perms.value.datasourcePermissions = new Perms(datasourcePermissions);
      perms.value.datasourceSql = new Perms(datasourceSql);
      return Promise.all([datasourcePermissions, datasourceSql]);
    });
  }

  async function loadTables() {
    tables.value = [];
    perms.value.tables = undefined;
    // no counts: they can be slow (the entity filter of a view is evaluated), see loadTablesCounts
    return api.get(u`/datasource/${datasource.value.name}/tables`).then((response) => {
      perms.value.tables = new Perms(response);
      tables.value = response.data;
      return response;
    });
  }

  let tablesCountsRequest = 0;

  // ponytail: one request for all the tables, so the slowest view delays all the counts; per table requests if it matters
  async function loadTablesCounts() {
    const request = ++tablesCountsRequest;
    const dsName = datasource.value.name;
    tablesCountsLoading.value = true;
    return api
      .get(u`/datasource/${dsName}/tables`, { params: { counts: true } })
      .then((response) => {
        // ignore the counts of a datasource that is not the current one anymore
        if (request !== tablesCountsRequest || datasource.value.name !== dsName) return;
        const counts = new Map<string, TableDto>(response.data.map((t: TableDto) => [t.name, t]));
        // update in place: the tables array is not replaced, so watchers of a tables reload do not fire again
        tables.value.forEach((t) => {
          t.variableCount = counts.get(t.name)?.variableCount;
          t.valueSetCount = counts.get(t.name)?.valueSetCount;
        });
      })
      .catch((err) => {
        if (request === tablesCountsRequest) notifyError(err);
      })
      .finally(() => {
        if (request === tablesCountsRequest) tablesCountsLoading.value = false;
      });
  }

  async function loadTable(name: string) {
    // on a reload of the same table, keep the current state so that the page stays rendered
    if (table.value.name !== name || table.value.datasourceName !== datasource.value.name) {
      table.value = {} as TableDto;
      view.value = {} as ViewDto;
      tableIndex.value = {} as TableIndexStatusDto;
      perms.value.table = undefined;
      perms.value.tableValueSets = undefined;
      perms.value.tableIndex = undefined;
      perms.value.viewXml = undefined;
      perms.value.viewSourceValues = undefined;
      variables.value = [];
      perms.value.variables = undefined;
    }
    // the counts can be slow (the entity filter of a view is evaluated), so they are loaded afterwards
    return api.get(u`/datasource/${datasource.value.name}/table/${name}`).then((response) => {
      perms.value.table = new Perms(response);
      table.value = response.data;
      void loadTableCounts(name);
      return Promise.all([
        table.value.viewType !== undefined ? loadView(name) : Promise.resolve(),
        loadTableVariables(),
        api.options(u`/datasource/${datasource.value.name}/table/${name}/valueSets`).then((response) => {
          perms.value.tableValueSets = new Perms(response);
          return response;
        }),
        api.options(u`/project/${datasource.value.name}/permissions/table/${name}`).then((response) => {
          perms.value.tablePermissions = new Perms(response);
          return response;
        }),
      ]);
    });
  }

  // the views using a table are not part of its state: they change while the table stays the current one
  async function loadTableDependents(name: string) {
    return api.get(u`/datasource/${datasource.value.name}/table/${name}`).then((response) => {
      if (table.value.name === name) {
        table.value.dependents = response.data.dependents;
        table.value.hiddenDependents = response.data.hiddenDependents;
      }
    });
  }

  let countsRequest = 0;

  async function loadTableCounts(name: string) {
    const request = ++countsRequest;
    tableCountsLoading.value = true;
    return api
      .get(u`/datasource/${datasource.value.name}/table/${name}`, { params: { counts: true } })
      .then((response) => {
        // ignore the counts of a table that is not the current one anymore
        if (request === countsRequest && table.value.name === name) {
          table.value = {
            ...table.value,
            variableCount: response.data.variableCount,
            valueSetCount: response.data.valueSetCount,
          };
        }
      })
      .catch((err) => {
        if (request === countsRequest) notifyError(err);
      })
      .finally(() => {
        if (request === countsRequest) tableCountsLoading.value = false;
      });
  }

  async function loadView(name: string) {
    view.value = {} as ViewDto;
    const [response, viewXml] = await Promise.all([
      api.get(u`/datasource/${datasource.value.name}/view/${name}`),
      api
        .options(u`/datasource/${datasource.value.name}/view/${name}/xml`)
        .then((xmlResponse) => new Perms(xmlResponse))
        .catch(() => undefined),
    ]);
    view.value = response.data;
    perms.value.viewXml = viewXml;
    perms.value.viewSourceValues = await canReadViewSourceValues(view.value);
    return response;
  }

  // values of each source table, or edit of each source resource, as the server requires to change the scripts
  async function canReadViewSourceValues(viewDto: ViewDto) {
    const resourceView = table.value.viewType === 'ResourceView';
    const permitted = await Promise.all(
      (viewDto.from ?? []).map((f) => {
        const [project, name] = splitRef(f);
        const url = resourceView
          ? u`/project/${project}/resource/${name}`
          : u`/datasource/${project}/table/${name}/valueSets`;
        return api
          .options(url)
          .then((response) => (resourceView ? new Perms(response).canUpdate() : new Perms(response).canRead()))
          .catch(() => false);
      }),
    );
    return permitted.every((p) => p);
  }

  // the projects in which a view can be created; one that cannot be checked is left out
  async function getViewDestinations() {
    const projectsStore = useProjectsStore();
    await projectsStore.initProjects();
    const projectNames = projectsStore.projects.map((p) => p.name);
    const destinations = await Promise.all(
      projectNames.map((name) =>
        api
          .options(u`/datasource/${name}/views`)
          .then((response) => new Perms(response).canCreate())
          .catch(() => false),
      ),
    );
    return projectNames.filter((_, idx) => destinations[idx]);
  }

  async function loadTableVariables() {
    variables.value = [];
    perms.value.variables = undefined;
    return api.get(u`/datasource/${datasource.value.name}/table/${table.value.name}/variables`).then((response) => {
      perms.value.variables = new Perms(response);
      variables.value = response.data;
      return response;
    });
  }

  async function getTableVariables(dsName: string, tName: string) {
    return api.get(u`/datasource/${dsName}/table/${tName}/variables`).then((response) => {
      return response.data;
    });
  }

  async function loadTableVariable(name: string) {
    variable.value = {} as VariableDto;
    perms.value.variable = undefined;
    return api
      .get(u`/datasource/${datasource.value.name}/table/${table.value.name}/variable/${name}`)
      .then((response) => {
        perms.value.variable = new Perms(response);
        variable.value = response.data;
        return Promise.all([
          api
            .options(u`/project/${datasource.value.name}/permissions/table/${table.value.name}/variable/${name}`)
            .then((response) => {
              perms.value.variablePermissions = new Perms(response);
              return response;
            }),
          api
            .options(u`/datasource/${datasource.value.name}/table/${table.value.name}/variable/${name}/summary`)
            .then((response) => {
              perms.value.variableSummary = new Perms(response);
              return response;
            }),
        ]);
      });
  }

  function isNewTableNameValid(name: string) {
    return name && name.trim() !== '' && name.trim() !== '*' && !tables.value.map((t) => t.name).includes(name.trim());
  }

  async function addTable(name: string, entityType: string) {
    return api.post(u`/datasource/${datasource.value.name}/tables`, {
      name: name.trim(),
      entityType: entityType ? entityType.trim() : 'Participant',
    });
  }

  async function addVariablesView(project: string, name: string, from: string[], variables: VariableDto[]) {
    return api.post(u`/datasource/${project}/views`, {
      name: name.trim(),
      from: from,
      'Magma.VariableListViewDto.view': { variables },
    });
  }

  async function addResourceView(project: string, name: string, from: string, view: ResourceViewDto) {
    return api.post(u`/datasource/${project}/views`, {
      name: name.trim(),
      from: [from],
      'Magma.ResourceViewDto.view': view,
    });
  }

  async function updateTable(original: TableDto, updated: TableDto) {
    return api.put(u`/datasource/${datasource.value.name}/table/${original.name}`, updated);
  }

  async function updateView(project: string, name: string, updated: ViewDto, comment: string) {
    return api.put(u`/datasource/${project}/view/${name}`, updated, { params: { comment } });
  }

  async function deleteTable(name: string) {
    return api.delete(u`/datasource/${datasource.value.name}/table/${name}`);
  }

  async function deleteTables(tables: string[] | undefined) {
    return api.delete(u`/datasource/${datasource.value.name}/tables`, {
      params: { table: tables },
      paramsSerializer: {
        indexes: null, // no brackets at all
      },
    });
  }

  async function deleteVariables(variables: string[] | undefined) {
    const type = table.value.viewType ? 'view' : 'table';
    return api
      .delete(u`/datasource/${datasource.value.name}/${type}/${table.value.name}/variables`, {
        params: { variable: variables },
        paramsSerializer: {
          indexes: null, // no brackets at all
        },
      })
      .then(() => loadTableVariables());
  }

  function downloadTablesDictionary(tables: string[] | undefined) {
    let uri = baseUrl + u`/datasource/${datasource.value.name}/tables/excel`;
    if (tables && tables.length > 0) {
      const params = new URLSearchParams();
      tables.forEach((t) => params.append('table', t));
      uri += '?' + params;
    }
    window.open(uri, '_self');
  }

  function downloadTableDictionary() {
    const uri = baseUrl + u`/datasource/${datasource.value.name}/table/${table.value.name}/variables/excel`;
    window.open(uri, '_self');
  }

  function downloadViews(tables: string[] | undefined) {
    let uri = baseUrl + u`/datasource/${datasource.value.name}/views`;
    if (tables && tables.length > 0) {
      const params = new URLSearchParams();
      tables.forEach((t) => params.append('views', t));
      uri += '?' + params;
    }
    window.open(uri, '_self');
  }

  function downloadView() {
    const uri = baseUrl + u`/datasource/${datasource.value.name}/view/${table.value.name}/xml`;
    window.open(uri, '_self');
  }

  function loadValueSets(offset: number, limit: number, select: string[] | undefined) {
    const params: { offset: number; limit: number; select: string | undefined } = { offset, limit, select: undefined };
    if (select && select.length > 0) {
      const names = select.map((name) => name.replace(/[.*+?^${}()|[\]\\/]/g, '\\$&'));
      params.select = `name().matches(/^${names.join('$|^')}$/)`;
    }
    return api
      .get(u`/datasource/${datasource.value.name}/table/${table.value.name}/valueSets`, { params })
      .then((response) => {
        return response.data;
      });
  }

  // create: fails with a conflict if the value set already exists
  function saveValueSet(identifier: string, variables: string[], values: ValueSetsDto_ValueDto[], create: boolean) {
    const dto: ValueSetsDto = {
      entityType: table.value.entityType,
      variables,
      valueSets: [{ identifier, values }],
    };
    return api.post(u`/datasource/${datasource.value.name}/table/${table.value.name}/valueSet`, dto, {
      params: { create },
    });
  }

  function deleteValueSets(identifiers: string[]) {
    // without identifiers, the server deletes all the value sets of the table
    if (identifiers.length === 0) return Promise.reject(new Error('No value sets to delete'));
    return api.delete(u`/datasource/${datasource.value.name}/table/${table.value.name}/valueSets`, {
      params: { id: identifiers },
      paramsSerializer: {
        indexes: null, // no brackets at all
      },
    });
  }

  function loadVariableSummary(localVar: VariableDto | undefined, fullIfCached: boolean, limit: number | undefined) {
    if (!localVar?.parentLink) return Promise.reject('No variable');
    const link = localVar
      ? `${localVar.parentLink?.link}/variable/${encodeURIComponent(localVar.name)}`
      : u`/datasource/${datasource.value.name}/table/${table.value.name}/variable`;
    const params: { fullIfCached: boolean; limit: number | undefined; resetCache: boolean | undefined } = {
      fullIfCached,
      limit,
      resetCache: undefined,
    };
    if (limit) {
      params.limit = limit;
    } else {
      params.resetCache = true;
    }
    return api.get(`${link}/summary`, { params }).then((response) => {
      return response.data;
    });
  }

  async function getAllTables(entityType: string | undefined): Promise<TableDto[]> {
    return api.get('/datasources/tables', { params: { entityType } }).then((response) => response.data as TableDto[]);
  }

  function addOrUpdateVariables(tName: string, localVars: VariableDto[]) {
    const link = u`/datasource/${datasource.value.name}/table/${tName}`;
    return api.post(`${link}/variables`, localVars);
  }

  function addVariable(localVar: VariableDto) {
    const tableType = table.value.viewType ? 'view' : 'table';
    const link = u`/datasource/${datasource.value.name}/${tableType}/${table.value.name}`;
    const isNew = variables.value === undefined || variables.value.find((v) => v.name === localVar.name) === undefined;
    localVar.entityType = table.value.entityType;
    if (isNew) {
      return api.post(`${link}/variables`, [localVar]).then(() => {
        return loadTableVariables();
      });
    }
    return api.put(link + u`/variable/${localVar.name}`, localVar).then(() => {
      return loadTableVariables();
    });
  }

  function updateVariable(localVar: VariableDto) {
    const tableType = table.value.viewType ? 'view' : 'table';
    localVar.entityType = table.value.entityType;
    return api
      .put(
        u`/datasource/${datasource.value.name}/${tableType}/${table.value.name}/variable/${variable.value.name}`,
        localVar,
      )
      .then(() => {
        return loadTableVariables();
      });
  }

  function saveDerivedVariable(localVar: VariableDto, comment: string | undefined) {
    const link = u`/datasource/${datasource.value.name}/view/${table.value.name}`;
    return api.put(link + u`/variable/${variable.value.name}`, localVar, { params: { comment } }).then(() => {
      return Promise.all([loadTableVariable(localVar.name), loadTableVariables()]);
    });
  }

  function variableVcsUrl(name: string) {
    return u`/datasource/${datasource.value.name}/view/${table.value.name}/vcs/variable/${name}`;
  }

  async function getVariableCommits(name: string): Promise<VcsCommitInfosDto> {
    return api.get(`${variableVcsUrl(name)}/commits`).then((response) => response.data);
  }

  async function getVariableCommit(name: string, commitId: string): Promise<VcsCommitInfoDto> {
    return api.get(variableVcsUrl(name) + u`/commit/${commitId}`).then((response) => response.data);
  }

  async function getVariableCommitFromHead(name: string, commitId: string): Promise<VcsCommitInfoDto> {
    return api.get(variableVcsUrl(name) + u`/commit/head/${commitId}`).then((response) => response.data);
  }

  async function getVariableBlob(name: string, commitId: string): Promise<VcsCommitInfoDto> {
    return api.get(variableVcsUrl(name) + u`/blob/${commitId}`).then((response) => response.data);
  }

  function viewVcsUrl() {
    return u`/datasource/${datasource.value.name}/view/${table.value.name}/vcs`;
  }

  async function getViewCommits(): Promise<VcsCommitInfosDto> {
    return api.get(`${viewVcsUrl()}/commits`).then((response) => response.data);
  }

  async function getViewCommit(commitId: string): Promise<VcsCommitInfoDto> {
    return api.get(viewVcsUrl() + u`/commit/${commitId}`).then((response) => response.data);
  }

  async function getViewCommitFromHead(commitId: string): Promise<VcsCommitInfoDto> {
    return api.get(viewVcsUrl() + u`/commit/head/${commitId}`).then((response) => response.data);
  }

  async function getViewTags(): Promise<VcsTagInfosDto> {
    return api.get(`${viewVcsUrl()}/tags`).then((response) => response.data);
  }

  async function createViewTag(name: string, message: string | undefined) {
    const params = new URLSearchParams({ name });
    if (message) params.append('message', message);
    return api.post(`${viewVcsUrl()}/tags`, params);
  }

  async function getViewAtTag(name: string): Promise<ViewDto> {
    return api.get(`${viewVcsUrl()}/tag/view`, { params: { name } }).then((response) => response.data);
  }

  async function restoreViewCommit(commitId: string) {
    return api.post(viewVcsUrl() + u`/commit/${commitId}/_restore`);
  }

  function downloadViewTag(name: string) {
    window.open(`${baseUrl}${viewVcsUrl()}/tag/xml?${new URLSearchParams({ name })}`, '_self');
  }

  async function createView(destination: string, view: ViewDto) {
    delete view.datasourceName;
    delete view.status;
    return api.post(u`/datasource/${destination}/views`, view);
  }

  async function getView(project: string, name: string) {
    return api.get(u`/datasource/${project}/view/${name}`).then((response) => {
      return response.data;
    });
  }

  async function annotate(
    variables: VariableDto[],
    taxonomy: string,
    vocabulary: string,
    termOrTexts: string | { [key: string]: string | undefined },
  ) {
    const grouped = groupVariablesByTableLink(variables);

    return Promise.all(
      Object.keys(grouped).map((tableLink) => {
        grouped[tableLink]?.forEach((v) => {
          if (v.attributes === undefined) {
            v.attributes = [];
          }
          // filter out existing annotations
          v.attributes = v.attributes.filter((a) => a.namespace !== taxonomy || a.name !== vocabulary);
          // add new annotations
          if (typeof termOrTexts === 'string') {
            v.attributes.push({ namespace: taxonomy, name: vocabulary, value: termOrTexts });
          } else {
            for (const [key, value] of Object.entries(termOrTexts)) {
              if (value !== undefined && value.trim() !== '') {
                const locale = key === 'default' ? undefined : key;
                v.attributes.push({ namespace: taxonomy, name: vocabulary, locale, value });
              }
            }
          }
        });
        return api.post(`${tableLink}/variables`, variables);
      }),
    );
  }

  async function deleteAnnotation(variables: VariableDto[], taxonomy: string, vocabulary: string) {
    const grouped = groupVariablesByTableLink(variables);

    return Promise.all(
      Object.keys(grouped).map((tableLink) => {
        grouped[tableLink]?.forEach((v) => {
          if (v.attributes !== undefined) {
            v.attributes = v.attributes.filter((a) => a.namespace !== taxonomy || a.name !== vocabulary);
          }
        });
        return api.post(`${tableLink}/variables`, variables);
      }),
    );
  }

  function groupVariablesByTableLink(variables: VariableDto[]) {
    const grouped: { [key: string]: VariableDto[] } = {};
    variables.forEach((v) => {
      const key = v.parentLink?.link;
      if (key) {
        if (!grouped[key]) {
          grouped[key] = [];
        }
        grouped[key].push(v);
      }
    });
    return grouped;
  }

  async function applyAttributes(variable: VariableDto, attributes: AttributeDto[]) {
    const parentLink = variable.parentLink?.link;
    if (!parentLink) return Promise.reject('No parent link found');

    if (variable.attributes === undefined) {
      variable.attributes = [];
    }
    variable.attributes.push(...attributes);

    return api.post(`${parentLink}/variables`, [variable]);
  }

  async function deleteAttributes(variable: VariableDto, namespace: string | undefined, name: string) {
    const parentLink = variable.parentLink?.link;
    if (!parentLink) return Promise.reject('No parent link found');

    if (variable.attributes !== undefined) {
      variable.attributes = variable.attributes.filter((a) => a.namespace !== namespace || a.name !== name);
    }

    return api.post(`${parentLink}/variables`, [variable]);
  }

  async function reconnectView(pName: string, name: string) {
    return api.put(u`/datasource/${pName}/view/${name}/_init`);
  }

  //
  // Table summary: indexing and contingency
  //

  async function getContingencyTable(var0: string, var1: string): Promise<QueryResultDto> {
    return api
      .get(u`/datasource/${datasource.value.name}/table/${table.value.name}/_contingency`, {
        params: {
          v0: var0,
          v1: var1,
        },
      })
      .then((response) => response.data);
  }

  async function loadTableIndex() {
    return api
      .get(u`/datasource/${datasource.value.name}/table/${table.value.name}/index`)
      .then((response) => {
        perms.value.tableIndex = new Perms(response);
        tableIndex.value = response.data;
      });
  }

  async function updateTableIndex() {
    return api.put(u`/datasource/${datasource.value.name}/table/${table.value.name}/index`).finally(loadTableIndex);
  }

  async function deleteTableIndex() {
    return api.delete(u`/datasource/${datasource.value.name}/table/${table.value.name}/index`).finally(loadTableIndex);
  }

  async function scheduleTableIndex(schedule: ScheduleDto) {
    return api
      .put(u`/datasource/${datasource.value.name}/table/${table.value.name}/index/schedule`, schedule)
      .finally(loadTableIndex);
  }

  //
  // Entities
  //

  async function getEntityValueSet(datasource: string, table: string, entity: string) {
    return api.get(u`/datasource/${datasource}/table/${table}/valueSet/${entity}`).then((response) => response.data);
  }

  return {
    datasource,
    tables,
    table,
    tableCountsLoading,
    tablesCountsLoading,
    view,
    tableIndex,
    tableHasDependents,
    variables,
    variable,
    variableAttributesBundles,
    perms,
    initDatasourceTables,
    loadTablesCounts,
    initDatasourceTable,
    initDatasourceTableVariables,
    initDatasourceTableVariable,
    loadTable,
    loadTableIndex,
    updateTableIndex,
    deleteTableIndex,
    scheduleTableIndex,
    loadTableVariables,
    getTableVariables,
    isNewTableNameValid,
    addTable,
    addOrUpdateVariables,
    addVariablesView,
    addResourceView,
    updateTable,
    updateView,
    deleteTable,
    deleteTables,
    deleteVariables,
    downloadTablesDictionary,
    downloadTableDictionary,
    downloadViews,
    getViewDestinations,
    downloadView,
    loadValueSets,
    saveValueSet,
    deleteValueSets,
    loadTableVariable,
    loadVariableSummary,
    addVariable,
    updateVariable,
    saveDerivedVariable,
    getVariableCommits,
    getVariableCommit,
    getVariableCommitFromHead,
    getVariableBlob,
    getViewCommits,
    getViewCommit,
    getViewCommitFromHead,
    getViewTags,
    createViewTag,
    getViewAtTag,
    restoreViewCommit,
    downloadViewTag,
    getAllTables,
    createView,
    getView,
    annotate,
    deleteAnnotation,
    applyAttributes,
    deleteAttributes,
    reset,
    reconnectView,
    getContingencyTable,
    getEntityValueSet,
  };
});

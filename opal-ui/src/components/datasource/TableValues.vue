<template>
  <div>
    <q-table
      ref="tableRef"
      flat
      :rows="rows"
      :columns="columns"
      row-key="_id"
      v-model:pagination="pagination"
      :rows-per-page-options="[10, 20, 50, 100]"
      :loading="loading"
      :visible-columns="visibleColumns"
      @request="onRequest"
      :selection="canEdit ? 'multiple' : 'none'"
      v-model:selected="selected"
      class="table-values"
    >
      <template v-slot:top>
        <div class="row q-gutter-sm items-center">
          <template v-if="canEdit">
            <q-btn color="primary" icon="add" :title="t('add_value_set')" size="sm" @click="onShowAdd" />
            <q-btn
              outline
              color="red"
              icon="delete"
              :title="t('delete')"
              size="sm"
              :disable="selected.length === 0"
              @click="showDelete = true"
            />
          </template>
          <q-select
            v-model="visibleColumns"
            multiple
            flat
            dense
            options-dense
            display-value=""
            :label="t('select_columns')"
            emit-value
            map-options
            :options="selectableColumns"
            option-value="name"
            options-cover
            use-input
            @filter="onFilter"
            style="min-width: 150px"
            @popup-hide="onVariableSelection"
          >
            <template v-slot:option="{ itemProps, opt, selected, toggleOption }">
              <q-item v-bind="itemProps" v-if="!opt.required">
                <q-item-section>
                  <q-item-label>{{ opt.label }}</q-item-label>
                </q-item-section>
                <q-item-section side>
                  <q-toggle :model-value="selected" @update:model-value="toggleOption(opt)" />
                </q-item-section>
              </q-item>
            </template>
          </q-select>
        </div>
      </template>
      <template v-slot:header="props">
        <q-tr :props="props">
          <q-th v-if="canEdit" auto-width>
            <q-checkbox v-model="props.selected" dense />
          </q-th>
          <q-th v-for="col in props.cols" :key="col.name" :props="props">
            <span>{{ col.label }}</span>
            <div v-if="col.variable" class="text-grey-7 text-caption">
              <span>{{ col.variable.valueType }}</span>
              <q-badge v-if="col.variable.isRepeatable && col.variable.occurrenceGroup" color="grey-6 on-right">
                {{ col.variable.occurrenceGroup }}
              </q-badge>
            </div>
          </q-th>
        </q-tr>
      </template>
      <template v-slot:body-cell-_id="props">
        <q-td :props="props" auto-width class="text-no-wrap">
          <router-link
            :to="{ path: '/search/entity', query: { id: props.value, type: datasourceStore.table?.entityType } }"
            >{{ props.value }}</router-link
          >
          <span v-if="canEdit" class="row-tools">
            <q-btn
              rounded
              dense
              flat
              size="sm"
              color="secondary"
              icon="edit"
              :title="t('edit')"
              class="q-ml-xs"
              @click="onShowEdit(props.row)"
            />
          </span>
        </q-td>
      </template>
      <template v-for="col in visibleColumns" v-slot:[`body-cell-${col}`]="props" :key="col">
        <q-td :props="props">
          <value-cell :value="props.value" :variable="getVariable(col)" />
        </q-td>
      </template>
    </q-table>
    <edit-value-set-dialog
      v-model="showEdit"
      :identifier="editId"
      :selection="visibleColumns"
      @saved="onChanged(editId ? 0 : 1)"
    />
    <confirm-dialog
      v-model="showDelete"
      :title="t('delete')"
      :text="t('delete_value_sets_confirm', { count: selected.length })"
      @confirm="onDelete"
    />
  </div>
</template>

<script setup lang="ts">
import type { QTableColumn } from 'quasar';
import type { ValueSetsDto, VariableDto } from 'src/models/Magma';
import ValueCell from 'src/components/datasource/ValueCell.vue';
import EditValueSetDialog from 'src/components/datasource/EditValueSetDialog.vue';
import ConfirmDialog from 'src/components/ConfirmDialog.vue';
import { notifyError } from 'src/utils/notify';
import { DefaultAlignment } from 'src/components/models';

interface TableValuesProps {
  variable?: VariableDto;
}

const props = defineProps<TableValuesProps>();

const { t } = useI18n();
const route = useRoute();
const datasourceStore = useDatasourceStore();

const tableRef = ref();
const loading = ref(false);
const pagination = ref({
  sortBy: 'desc',
  descending: false,
  page: 1,
  rowsPerPage: 20,
  rowsNumber: 0,
});
const COLUMNS_COUNT = 20;

// eslint-disable-next-line @typescript-eslint/no-explicit-any
const rows = ref<{ [key: string]: any }[]>([]);
const columns = ref<QTableColumn[]>([]);
const visibleColumns = ref<string[]>([]);
const varFilter = ref<string>('');
// eslint-disable-next-line @typescript-eslint/no-explicit-any
const selected = ref<{ [key: string]: any }[]>([]);
const showEdit = ref(false);
const showDelete = ref(false);
const editId = ref<string>();

const dsName = computed(() => route.params.id as string);
const tName = computed(() => route.params.tid as string);
const selectableColumns = computed(() =>
  columns.value.filter(
    (c) => c.name !== 'ID' && (varFilter.value === '' || c.name.toLowerCase().indexOf(varFilter.value) > -1),
  ),
);

// the values of a view are computed, only an administrator of the table can write them
const canEdit = computed(
  () => datasourceStore.table.viewType === undefined && !!datasourceStore.perms.tableValueSets?.canDelete(),
);

onMounted(() => {
  init();
});

watch([dsName, tName, () => props.variable], () => {
  init();
});

function init() {
  // the selection is kept from a page to another, not from a table to another
  selected.value = [];
  loading.value = true;
  datasourceStore
    .initDatasourceTableVariables(dsName.value, tName.value)
    .then(() => {
      loading.value = false;
      pagination.value.rowsNumber = datasourceStore.table.valueSetCount || 0;
      columns.value = datasourceStore.variables.map((v) => ({
        name: v.name,
        label: v.name,
        align: DefaultAlignment,
        field: v.name,
        required: false,
        variable: v,
      }));
      visibleColumns.value = columns.value
        .map((c) => c.name)
        .filter((n) => (props.variable ? props.variable.name === n : true))
        .slice(0, COLUMNS_COUNT);
      columns.value.unshift({
        name: '_id',
        required: true,
        label: t('id'),
        align: DefaultAlignment,
        field: '_id',
        format: (val: string) => val,
        sortable: false,
      });
    })
    .then(() => {
      tableRef.value.requestServerInteraction();
    });
}

// eslint-disable-next-line @typescript-eslint/no-explicit-any
function onFilter(val: string, update: any) {
  update(() => {
    varFilter.value = val.toLowerCase();
  });
}

// eslint-disable-next-line @typescript-eslint/no-explicit-any
function onRequest(props: any) {
  const { page, rowsPerPage, sortBy, descending } = props.pagination;

  const offset = (page - 1) * rowsPerPage;
  const limit = rowsPerPage;
  const select = visibleColumns.value;
  loading.value = true;
  datasourceStore
    .loadValueSets(offset, limit, select)
    .then((res: ValueSetsDto) => {
      if (res.valueSets) {
        rows.value = res.valueSets.map((vs) => {
          const row = { _id: vs.identifier };
          vs.values.forEach((val, idx: number) => {
            if (res.variables[idx])
              // eslint-disable-next-line @typescript-eslint/no-explicit-any
              (row as any)[res.variables[idx]] = val;
          });
          return row;
        });
      } else {
        rows.value = [];
      }
      // don't forget to update local pagination object
      pagination.value.page = page;
      pagination.value.rowsPerPage = rowsPerPage;
      pagination.value.sortBy = sortBy;
      pagination.value.descending = descending;
      loading.value = false;
    })
    .catch((err) => {
      notifyError(err);
      loading.value = false;
    });
}

function onVariableSelection() {
  tableRef.value.requestServerInteraction();
}

function getVariable(name: string) {
  return datasourceStore.variables.find((v) => v.name === name) || ({ name } as VariableDto);
}

// the form shows first the variables of the visible columns
// eslint-disable-next-line @typescript-eslint/no-explicit-any
function onShowEdit(row: { [key: string]: any } | undefined) {
  editId.value = row?._id;
  showEdit.value = true;
}

function onShowAdd() {
  onShowEdit(undefined);
}

function onDelete() {
  datasourceStore
    .deleteValueSets(selected.value.map((row) => row._id))
    .then(() => {
      onChanged(-selected.value.length);
      selected.value = [];
    })
    .catch(notifyError);
}

// the count is updated in place: reloading it would replace this component by a spinner
function onChanged(delta: number) {
  const count = Math.max(0, (datasourceStore.table.valueSetCount || 0) + delta);
  datasourceStore.table.valueSetCount = count;
  pagination.value.rowsNumber = count;
  // the last page may have been emptied
  const lastPage = Math.max(1, Math.ceil(count / pagination.value.rowsPerPage));
  if (pagination.value.page > lastPage) pagination.value.page = lastPage;
  tableRef.value.requestServerInteraction({ pagination: pagination.value });
}
</script>

<style scoped>
/* the row tools are shown when the row is hovered or one of its tools has the focus */
.table-values :deep(tbody tr:not(:hover):not(:focus-within)) .row-tools {
  opacity: 0;
}
</style>

<template>
  <q-dialog v-model="showDialog" persistent @hide="onHide">
    <q-card class="dialog-lg">
      <q-card-section>
        <div class="text-h6">{{ t(editMode ? 'edit_value_set' : 'add_value_set') }}</div>
      </q-card-section>

      <q-separator />

      <q-card-section style="max-height: 70vh" class="scroll">
        <q-input
          v-model="entityId"
          dense
          :label="t('id') + (editMode ? '' : ' *')"
          :hint="editMode ? undefined : t('value_set_id_hint')"
          :disable="editMode"
          :error="conflict"
          :error-message="t('error.ValueSetAlreadyExists')"
          class="q-mb-md"
          @update:model-value="conflict = false"
        />
        <div v-if="loading" class="text-center q-pa-md">
          <q-spinner-dots size="lg" color="primary" />
        </div>
        <q-json-form
          v-else
          v-model="data"
          v-model:errors="errors"
          :schema="schema"
          :uischema="uischema"
          :config="config"
        />
      </q-card-section>

      <q-separator />

      <q-card-actions class="bg-grey-3">
        <q-select
          v-model="selectedNames"
          multiple
          dense
          options-dense
          display-value=""
          :label="t('variables')"
          :title="t('value_set_variables_hint')"
          :options="filteredNames"
          use-input
          input-debounce="0"
          style="min-width: 200px"
          @filter="onFilter"
        >
          <template v-slot:option="{ itemProps, opt, selected, toggleOption }">
            <q-item v-bind="itemProps">
              <q-item-section>
                <q-item-label>{{ opt }}</q-item-label>
              </q-item-section>
              <q-item-section side>
                <q-toggle :model-value="selected" @update:model-value="toggleOption(opt)" />
              </q-item-section>
            </q-item>
          </template>
        </q-select>
        <span class="text-hint q-ml-sm">{{ selectedNames.length }} / {{ datasourceStore.variables.length }}</span>
        <q-space />
        <q-btn flat :label="t('cancel')" color="secondary" v-close-popup />
        <q-btn flat :label="t('save')" color="primary" :disable="!isValid || loading || saving" @click="onSave" />
      </q-card-actions>
    </q-card>
  </q-dialog>
</template>

<script setup lang="ts">
import { QJsonForm } from '@obiba/quasar-ui-json-form';
import '@obiba/quasar-ui-json-form/dist/index.css';
import type { ValueSetsDto, ValueSetsDto_ValueDto } from 'src/models/Magma';
import { api, baseUrl } from 'src/boot/api';
import type { FileItem } from 'src/utils/valuesets';
import {
  changedIndexes,
  storedFiles,
  toBase64,
  toFormData,
  toSchema,
  toUiSchema,
  toValueDtos,
} from 'src/utils/valuesets';
import { notifyError } from 'src/utils/notify';

interface DialogProps {
  modelValue: boolean;
  // edit mode when an identifier is provided
  identifier?: string | undefined;
  // the names of the variables shown first in the form
  selection: string[];
}

const props = defineProps<DialogProps>();
const emit = defineEmits(['update:modelValue', 'saved']);

const { t } = useI18n();
const datasourceStore = useDatasourceStore();

const showDialog = ref(props.modelValue);
const entityId = ref('');
// eslint-disable-next-line @typescript-eslint/no-explicit-any
const data = ref<any>({});
// eslint-disable-next-line @typescript-eslint/no-explicit-any
const original = ref<any>({});
const errors = ref<unknown[]>([]);
const conflict = ref(false);
const saving = ref(false);
const loading = ref(false);
const selectedNames = ref<string[]>([]);
const nameFilter = ref('');

// all the variables of the table, the form data is named by their index
const variables = computed(() => datasourceStore.variables);
const editMode = computed(() => !!props.identifier);
// in the table order
const selected = computed(() => {
  const names = new Set(selectedNames.value);
  return variables.value.map((v, idx) => idx).filter((idx) => names.has(variables.value[idx]!.name));
});
const filteredNames = computed(() =>
  variables.value.map((v) => v.name).filter((name) => name.toLowerCase().includes(nameFilter.value)),
);
const schema = computed(() => toSchema(variables.value, selected.value));
const uischema = computed(() => toUiSchema(variables.value, selected.value));
const changed = computed(() => changedIndexes(selected.value, original.value, data.value));
const isValid = computed(
  () => entityId.value.trim().length > 0 && errors.value.length === 0 && changed.value.length > 0,
);

watch(
  () => props.modelValue,
  (value) => {
    if (value) {
      entityId.value = props.identifier || '';
      selectedNames.value = props.selection.filter((name) => variables.value.some((v) => v.name === name));
      conflict.value = false;
      init(undefined);
      if (props.identifier) loadValueSet(props.identifier);
    }
    showDialog.value = value;
  },
);

function init(valueSets: ValueSetsDto | undefined) {
  // the values of all the variables of the table, the selection is applied by the form
  const values: Record<string, ValueSetsDto_ValueDto> = {};
  valueSets?.variables.forEach((name, idx) => {
    const value = valueSets.valueSets[0]?.values[idx];
    if (value) values[name] = value;
  });
  original.value = toFormData(
    variables.value,
    variables.value.map((v) => values[v.name]),
  );
  data.value = JSON.parse(JSON.stringify(original.value));
}

function loadValueSet(identifier: string) {
  loading.value = true;
  datasourceStore
    .getEntityValueSet(datasourceStore.datasource.name, datasourceStore.table.name, identifier)
    .then(init)
    .catch(notifyError)
    .finally(() => (loading.value = false));
}

// eslint-disable-next-line @typescript-eslint/no-explicit-any
function onFilter(val: string, update: any) {
  update(() => {
    nameFilter.value = val.toLowerCase();
  });
}

// the link of a stored value is the one of the entity's value set
function valueUrl(link: string) {
  return link.replace('/valueSet/entity/', '/valueSet/');
}

// binary values: the file content is kept in the form data, it is sent with the other values
const config = {
  fileUpload: {
    upload: async (file: File) => ({
      fileName: file.name,
      size: file.size,
      content: toBase64(await file.arrayBuffer()),
    }),
    downloadUrl: (item: FileItem) => (item.link ? baseUrl + valueUrl(item.link) : undefined),
  },
};

// the stored values that are kept in a changed binary variable are sent again
async function loadContents(indexes: number[]) {
  await Promise.all(
    storedFiles(variables.value, indexes, data.value).map((item) =>
      api
        .get(valueUrl(item.link!), { responseType: 'arraybuffer' })
        .then((response) => (item.content = toBase64(response.data))),
    ),
  );
}

function onHide() {
  emit('update:modelValue', false);
}

async function save() {
  // only the changed values are written
  const indexes = changed.value;
  await loadContents(indexes);
  const values = toValueDtos(variables.value, data.value);
  return datasourceStore.saveValueSet(
    entityId.value.trim(),
    indexes.map((idx) => variables.value[idx]!.name),
    indexes.map((idx) => values[idx]!),
    !editMode.value,
  );
}

function onSave() {
  saving.value = true;
  save()
    .then(() => {
      emit('saved');
      showDialog.value = false;
    })
    .catch((err) => {
      if (err.response?.status === 409) conflict.value = true;
      else notifyError(err);
    })
    .finally(() => (saving.value = false));
}
</script>

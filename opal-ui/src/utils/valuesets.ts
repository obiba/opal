import { date } from 'quasar';
import type { ValueSetsDto_ValueDto, VariableDto } from 'src/models/Magma';
import { getLabelsString } from './attributes';

// Conversion between the values of a value set and the data of a JSON schema form.
// The form properties are named by the variable index in the table: variable names can contain dots,
// which JSON Forms would read as nested properties. The form shows the selected variables
// (indexes in the table, in the table order).

const DATETIME_MASK = 'YYYY-MM-DD HH:mm:ss';

type FormValue = string | number | boolean | undefined;

// a binary value: a stored one has a link to its content, an uploaded one has its content (base64)
export interface FileItem {
  fileName: string;
  size?: number | undefined;
  link?: string | undefined;
  content?: string | undefined;
}

type FormData = Record<string, FormValue | FormValue[] | FileItem[]>;

function isBinary(variable: VariableDto) {
  return variable.valueType === 'binary';
}

export function propertyName(index: number) {
  return `v${index}`;
}

function itemSchema(variable: VariableDto) {
  const type =
    variable.valueType === 'integer'
      ? 'integer'
      : variable.valueType === 'decimal'
        ? 'number'
        : variable.valueType === 'boolean'
          ? 'boolean'
          : 'string';
  if (type === 'boolean') {
    return { type, oneOf: [{ const: true, title: 'true' }, { const: false, title: 'false' }] };
  }
  // categorical: some categories are not missing codes
  const categories = variable.categories || [];
  if (categories.some((c) => !c.isMissing) && ['string', 'integer', 'number'].includes(type)) {
    return {
      type,
      oneOf: categories.map((c) => {
        const label = getLabelsString(c.attributes);
        return { const: type === 'string' ? c.name : Number(c.name), title: label ? `${c.name} - ${label}` : c.name };
      }),
    };
  }
  if (variable.valueType === 'date') return { type, format: 'date' };
  if (variable.valueType === 'datetime') return { type, format: 'date-fulltime' };
  return { type };
}

export function toSchema(variables: VariableDto[], selected: number[]) {
  const properties: Record<string, object> = {};
  selected.forEach((idx) => {
    const variable = variables[idx]!;
    const item = itemSchema(variable);
    if (isBinary(variable)) {
      // a list of files, one per occurrence
      properties[propertyName(idx)] = {
        type: 'array',
        format: 'files',
        items: { type: 'object' },
        ...(variable.isRepeatable ? {} : { maxItems: 1 }),
      };
      return;
    }
    properties[propertyName(idx)] = variable.isRepeatable
      ? { type: 'array', items: item }
      : item;
  });
  return { type: 'object', properties };
}

// the fields in two columns, one on small screens; the variable name is the label of the input,
// or the title of a list (repeatable or binary variable), and the variable label is the hint
export function toUiSchema(variables: VariableDto[], selected: number[]) {
  return {
    type: 'VerticalLayout',
    options: { class: 'row q-col-gutter-md' },
    elements: selected.map((idx) => {
      const variable = variables[idx]!;
      return {
        type: 'Control',
        scope: `#/properties/${propertyName(idx)}`,
        ...(variable.isRepeatable || isBinary(variable) ? { title: variable.name } : { label: variable.name }),
        hint: getLabelsString(variable.attributes) || undefined,
        options: { class: 'col-12 col-sm-6', dense: true },
      };
    }),
  };
}

function fromValue(variable: VariableDto, value: string | undefined): FormValue {
  if (value === undefined || value === '') return undefined;
  switch (variable.valueType) {
    case 'integer':
    case 'decimal':
      return Number(value);
    case 'boolean':
      return value === 'true';
    case 'datetime':
      return date.formatDate(new Date(value), DATETIME_MASK);
    default:
      return value;
  }
}

function toValue(variable: VariableDto, value: FormValue): string | undefined {
  if (value === undefined || value === null || value === '') return undefined;
  if (variable.valueType === 'datetime') {
    // sent with its timezone, the server would otherwise read it in its own
    return date.extractDate(value as string, DATETIME_MASK).toISOString();
  }
  return String(value);
}

export function toFormData(variables: VariableDto[], values: (ValueSetsDto_ValueDto | undefined)[]): FormData {
  const data: FormData = {};
  variables.forEach((variable, idx) => {
    const dto = values[idx];
    if (!dto) return;
    if (isBinary(variable)) {
      const stored = variable.isRepeatable ? dto.values || [] : [dto];
      const items: FileItem[] = stored
        .filter((v) => v.link)
        .map((v, i) => ({
          fileName: variable.isRepeatable ? `${variable.name}[${i + 1}]` : variable.name,
          size: v.length,
          link: v.link,
        }));
      if (items.length > 0) data[propertyName(idx)] = items;
      return;
    }
    const value = variable.isRepeatable
      ? (dto.values || []).map((v) => fromValue(variable, v.value))
      : fromValue(variable, dto.value);
    if (value !== undefined) data[propertyName(idx)] = value;
  });
  return data;
}

export function toValueDtos(variables: VariableDto[], data: FormData): ValueSetsDto_ValueDto[] {
  return variables.map((variable, idx) => {
    const value = data[propertyName(idx)];
    if (isBinary(variable)) {
      const items = (Array.isArray(value) ? value : []) as FileItem[];
      return variable.isRepeatable
        ? { values: items.map((item) => ({ value: item.content, values: [] })) }
        : { value: items[0]?.content, values: [] };
    }
    if (variable.isRepeatable) {
      const items = (Array.isArray(value) ? value : []) as FormValue[];
      return { values: items.map((item) => ({ value: toValue(variable, item), values: [] })) };
    }
    return { value: toValue(variable, value as FormValue), values: [] };
  });
}

function isEmpty(value: unknown) {
  return value === undefined || value === null || value === '' || (Array.isArray(value) && value.length === 0);
}

// the selected variables whose value was changed: the others are not written, which keeps what the
// form cannot show (the content of the binaries, the milliseconds of the date times...)
export function changedIndexes(selected: number[], original: FormData, data: FormData): number[] {
  return selected.filter((idx) => {
    const before = original[propertyName(idx)];
    const after = data[propertyName(idx)];
    if (isEmpty(before) || isEmpty(after)) return isEmpty(before) !== isEmpty(after);
    return JSON.stringify(before) !== JSON.stringify(after);
  });
}

// the stored files of the given binary variables, whose content is not loaded
export function storedFiles(variables: VariableDto[], indexes: number[], data: FormData): FileItem[] {
  return indexes
    .filter((idx) => isBinary(variables[idx]!))
    .flatMap((idx) => {
      const items = data[propertyName(idx)];
      return (Array.isArray(items) ? items : []) as FileItem[];
    })
    .filter((item) => typeof item.link === 'string' && item.content === undefined);
}

export function toBase64(buffer: ArrayBuffer): string {
  const bytes = new Uint8Array(buffer);
  let binary = '';
  // by chunks: too many arguments would overflow the stack
  for (let i = 0; i < bytes.length; i += 0x8000) {
    binary += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  }
  return btoa(binary);
}

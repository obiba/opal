import { describe, expect, it } from 'vitest';
import type { VariableDto } from 'src/models/Magma';
import { changedIndexes, storedFiles, toBase64, toFormData, toSchema, toUiSchema, toValueDtos } from './valuesets';

function variable(name: string, valueType: string, extra: Partial<VariableDto> = {}): VariableDto {
  return { name, valueType, isRepeatable: false, attributes: [], categories: [], ...extra } as unknown as VariableDto;
}

const variables = [
  variable('a.text', 'text'),
  variable('n', 'integer', {
    categories: [
      { name: '1', isMissing: false, attributes: [{ name: 'label', value: 'One' }] },
      { name: '9', isMissing: true, attributes: [] },
    ],
  } as Partial<VariableDto>),
  variable('w', 'decimal', { categories: [{ name: '999', isMissing: true, attributes: [] }] } as Partial<VariableDto>),
  variable('b', 'boolean'),
  variable('d', 'date', { isRepeatable: true }),
  variable('dt', 'datetime'),
];

describe('value set form', () => {
  it('builds a schema with one property per variable', () => {
    const props = toSchema(variables, [0, 1, 2, 3, 4, 5]).properties as Record<string, Record<string, unknown>>;
    expect(Object.keys(props)).toEqual(['v0', 'v1', 'v2', 'v3', 'v4', 'v5']);
    expect(props.v0).toEqual({ type: 'string' });
    // categorical: closed list of typed values
    expect(props.v1).toMatchObject({
      type: 'integer',
      oneOf: [
        { const: 1, title: '1 - One' },
        { const: 9, title: '9' },
      ],
    });
    // only missing codes: not categorical
    expect(props.v2).toEqual({ type: 'number' });
    expect(props.v4).toMatchObject({ type: 'array', items: { type: 'string', format: 'date' } });
    expect(props.v5).toMatchObject({ format: 'date-fulltime' });
  });

  it('labels the inputs with the variable names, and hints with their labels', () => {
    const labelled = [
      variable('a.text', 'text', { attributes: [{ name: 'label', value: 'Some text' }] } as Partial<VariableDto>),
      variable('d', 'date', { isRepeatable: true }),
    ];
    expect(toUiSchema(labelled, [0, 1]).elements).toEqual([
      {
        type: 'Control',
        scope: '#/properties/v0',
        label: 'a.text',
        hint: 'Some text',
        options: { class: 'col-12 col-sm-6', dense: true },
      },
      // a list has a title
      {
        type: 'Control',
        scope: '#/properties/v1',
        title: 'd',
        hint: undefined,
        options: { class: 'col-12 col-sm-6', dense: true },
      },
    ]);
  });

  it('converts values to form data and back', () => {
    const iso = new Date(2024, 0, 31, 13, 45, 10).toISOString();
    const values = [
      { value: 'x', values: [] },
      { value: '1', values: [] },
      { values: [] },
      { value: 'false', values: [] },
      { values: [{ value: '2024-01-01', values: [] }, { value: '2024-02-01', values: [] }] },
      { value: iso, values: [] },
    ];
    const data = toFormData(variables, values);
    expect(data).toEqual({
      v0: 'x',
      v1: 1,
      v3: false,
      v4: ['2024-01-01', '2024-02-01'],
      v5: '2024-01-31 13:45:10',
    });
    expect(toValueDtos(variables, data)).toEqual([
      { value: 'x', values: [] },
      { value: '1', values: [] },
      { value: undefined, values: [] },
      { value: 'false', values: [] },
      {
        values: [
          { value: '2024-01-01', values: [] },
          { value: '2024-02-01', values: [] },
        ],
      },
      { value: iso, values: [] },
    ]);
  });

  it('edits binary values as files, sent only when changed', () => {
    const vars = [variable('t', 'text'), variable('photo', 'binary'), variable('scans', 'binary', { isRepeatable: true })];
    const props = toSchema(vars, [0, 1, 2]).properties as Record<string, Record<string, unknown>>;
    expect(props.v1).toMatchObject({ type: 'array', format: 'files', maxItems: 1 });
    expect(props.v2).toMatchObject({ type: 'array', format: 'files' });
    expect(props.v2!.maxItems).toBeUndefined();

    const link = '/datasource/ds/table/t/valueSet/entity/1/variable/scans/value';
    const original = toFormData(vars, [
      { value: 'x', values: [] },
      { values: [] },
      { values: [{ value: '<binary>', link: `${link}?pos=0`, length: 3, values: [] }] },
    ]);
    expect(original).toEqual({
      v0: 'x',
      v2: [{ fileName: 'scans[1]', size: 3, link: `${link}?pos=0` }],
    });
    // unchanged values are not sent
    expect(changedIndexes([0, 1, 2], original, structuredClone(original))).toEqual([]);

    const data = structuredClone(original);
    data.v1 = [{ fileName: 'a.png', size: 3, content: 'YWJj' }];
    (data.v2 as { content?: string }[])[0]!.content = 'eHl6';
    expect(changedIndexes([0, 1, 2], original, data)).toEqual([1, 2]);
    // nor the ones of the variables that are not selected
    expect(changedIndexes([0, 2], original, data)).toEqual([2]);
    expect(toValueDtos(vars, data)).toEqual([
      { value: 'x', values: [] },
      { value: 'YWJj', values: [] },
      { values: [{ value: 'eHl6', values: [] }] },
    ]);
    // only the stored files of binary variables are loaded (a string has a link() method)
    data.v0 = 'abc';
    delete (data.v2 as { content?: string }[])[0]!.content;
    expect(storedFiles(vars, [0, 1, 2], data)).toEqual([{ fileName: 'scans[1]', size: 3, link: `${link}?pos=0` }]);
    // a removed file clears the value
    expect(toValueDtos(vars, { v1: [] })[1]).toEqual({ value: undefined, values: [] });
  });

  it('encodes binary content in base64', () => {
    expect(toBase64(new TextEncoder().encode('abc').buffer as ArrayBuffer)).toBe('YWJj');
    const big = new Uint8Array(100000).fill(65);
    expect(atob(toBase64(big.buffer))).toHaveLength(100000);
  });

  it('shows the selected variables only', () => {
    const props = toSchema(variables, [0, 3]).properties;
    expect(Object.keys(props)).toEqual(['v0', 'v3']);
    // a cleared value is a change, an empty list is no value
    expect(changedIndexes([0, 1, 4], { v0: 'x', v4: [] }, { v0: '', v1: undefined })).toEqual([0]);
  });
});

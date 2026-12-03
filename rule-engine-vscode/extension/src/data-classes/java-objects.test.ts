import { expect, test } from 'vitest';
import { dmnObjects, type JavaField, listElement } from './java-objects';

const field = (name: string, type: string): JavaField => ({ name, type });

const javaTypes = new Map<string, JavaField[]>([
  [
    'com.acme.Invoice',
    [
      field('customerTier', 'String'),
      field('orderAmount', 'BigDecimal'),
      field('due', 'Date'),
      field('customer', 'com.acme.Customer'),
      field('lines', 'List<com.acme.Line>'),
      field('tags', 'List<String>'),
      field('locale', 'java.util.Locale'),
      field('extras', 'java.util.Map<String,String>'),
      field('attachment', 'com.acme.Attachment'),
      field('odd', 'constructor')
    ]
  ],
  ['com.acme.Customer', [field('tier', 'String'), field('since', 'DateTime')]],
  ['com.acme.Line', [field('amount', 'BigDecimal'), field('product', 'String')]],
  ['com.acme.Attachment', [field('file', 'java.io.File')]],
  ['com.acme.Person', [field('name', 'String'), field('parent', 'com.acme.Person'), field('children', 'List<com.acme.Person>')]]
]);

test('listElement: the element of an Ivy or a Java list', () => {
  expect(listElement('List<com.acme.Line>')).toBe('com.acme.Line');
  expect(listElement('java.util.List<String>')).toBe('String');
  expect(listElement('java.util.Map<String,String>')).toBeUndefined();
  expect(listElement('MyList<String>')).toBeUndefined();
  expect(listElement('String')).toBeUndefined();
});

test('values, lists and data classes, as deep as they go', () => {
  const objects = dmnObjects(javaTypes, ['com.acme.Invoice']);
  expect(objects.get('com.acme.Invoice')?.fields).toEqual([
    { name: 'customerTier', type: 'string' },
    { name: 'orderAmount', type: 'number' },
    { name: 'due', type: 'date' },
    { name: 'customer', type: { dataClass: 'com.acme.Customer' } },
    { name: 'lines', type: { listOf: { dataClass: 'com.acme.Line' } } },
    { name: 'tags', type: { listOf: 'string' } }
  ]);
  expect([...objects.keys()]).toEqual(['com.acme.Invoice', 'com.acme.Customer', 'com.acme.Line']);
  expect(objects.get('com.acme.Customer')).toEqual({
    dataClass: 'Customer',
    fullQualifiedName: 'com.acme.Customer',
    fields: [
      { name: 'tier', type: 'string' },
      { name: 'since', type: 'date and time' }
    ]
  });
});

test('a data class without a field to use is left out, as root too', () => {
  const objects = dmnObjects(javaTypes, ['com.acme.Invoice', 'com.acme.Attachment', 'com.acme.Unknown']);
  expect(objects.has('com.acme.Attachment')).toBe(false);
  expect(objects.has('com.acme.Unknown')).toBe(false);
});

test('a data class that contains itself', () => {
  const person = dmnObjects(javaTypes, ['com.acme.Person']).get('com.acme.Person');
  expect(person?.fields).toEqual([
    { name: 'name', type: 'string' },
    { name: 'parent', type: { dataClass: 'com.acme.Person' } },
    { name: 'children', type: { listOf: { dataClass: 'com.acme.Person' } } }
  ]);
});

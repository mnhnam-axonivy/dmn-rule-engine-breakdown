import { XMLValidator } from 'fast-xml-parser';
import path from 'path';
import { fileURLToPath } from 'url';
import { expect, test } from 'vitest';
import { projectDataClasses } from '../data-classes/project-data-classes';
import { ruleDmn } from '../page/page-data';
import { type DmnField, type DmnObject, type DmnRule, generateDmn, generateTemplate } from './dmn-generator';
import { decisionName } from './dmn-names';

const object = (fullQualifiedName: string, fields: DmnField[]): DmnObject => ({
  dataClass: fullQualifiedName.slice(fullQualifiedName.lastIndexOf('.') + 1),
  fullQualifiedName,
  fields
});
const invoice = object('com.acme.Invoice', [
  { name: 'customerTier', type: 'string' },
  { name: 'orderAmount', type: 'number' },
  { name: 'customer', type: { dataClass: 'com.acme.Customer' } },
  { name: 'lines', type: { listOf: { dataClass: 'com.acme.Line' } } },
  { name: 'tags', type: { listOf: 'string' } }
]);
const customer = object('com.acme.Customer', [
  { name: 'tier', type: 'string' },
  { name: 'since', type: 'date' }
]);
const line = object('com.acme.Line', [{ name: 'amount', type: 'number' }]);
const discount = object('com.acme.Discount', [
  { name: 'percent', type: 'number' },
  { name: 'reason', type: 'string' },
  { name: 'validUntil', type: 'date' },
  { name: 'approver', type: { dataClass: 'com.acme.Customer' } }
]);
const objects = [invoice, customer, line, discount];

const rule = (input: string, output: string, more: DmnObject[] = []): DmnRule => ({
  model: 'invoice-discount',
  input,
  output,
  objects: [...objects, ...more],
  description: 'd'
});
const invoiceDiscount = generateDmn(rule('com.acme.Invoice', 'com.acme.Discount'));

test('decisionName: like its single output, otherwise like the model, but never like its input', () => {
  expect(decisionName('pricing', 'invoice', [{ name: 'percent' }])).toBe('percent');
  expect(decisionName('invoice-discount', 'invoice', [{ name: 'percent' }, { name: 'reason' }])).toBe('invoice_discount');
  expect(decisionName('invoice', 'invoice', [{ name: 'percent' }, { name: 'reason' }])).toBe('invoiceResult');
});

test('a type per data class and per list', () => {
  const names = [...invoiceDiscount.matchAll(/<itemDefinition id="[^"]+" name="([^"]+)" isCollection="(true|false)"/g)];
  expect(names.map(([, name, collection]) => `${name}${collection === 'true' ? '[]' : ''}`)).toEqual([
    'tInvoice',
    'tCustomer',
    'tLine',
    'tLineList[]',
    'tStringList[]',
    'tDiscount'
  ]);
  expect(invoiceDiscount).toContain(
    '<itemComponent id="_type_1_3" name="customer" isCollection="false">\n      <typeRef>tCustomer</typeRef>'
  );
  expect(invoiceDiscount).toContain('<itemDefinition id="_type_4" name="tLineList" isCollection="true">\n    <typeRef>tLine</typeRef>');
});

test('the input data class is one input data, with a column per value down through its data classes', () => {
  expect(invoiceDiscount).toContain('<variable id="_input_1_variable" name="invoice" typeRef="tInvoice"/>');
  const columns = [...invoiceDiscount.matchAll(/<inputExpression id="[^"]+" typeRef="([^"]+)">\s*<text>([^<]+)<\/text>/g)];
  expect(columns.map(([, typeRef, text]) => `${text}: ${typeRef}`)).toEqual([
    'invoice.customerTier: string',
    'invoice.orderAmount: number',
    'invoice.customer.tier: string',
    'invoice.customer.since: date',
    'invoice.lines: tLineList',
    'invoice.tags: tStringList'
  ]);
});

test('the output data class types the result, with a column per field', () => {
  expect(invoiceDiscount).toContain('<variable id="_decision_variable" name="invoice_discount" typeRef="tDiscount"/>');
  expect(invoiceDiscount).toContain('<output id="_table_output_4" name="approver" typeRef="tCustomer"/>');
  const defaults = [...invoiceDiscount.matchAll(/<outputEntry id="[^"]+">\s*<text>([^<]+)<\/text>/g)].map(([, text]) => text);
  expect(defaults).toEqual(['0', '&quot;&quot;', 'null', 'null']);
});

test('a single output field is the result of the decision', () => {
  const price = object('com.acme.Price', [{ name: 'amount', type: 'number' }]);
  const dmn = generateDmn(rule('com.acme.Invoice', 'com.acme.Price', [price]));
  expect(dmn).toContain('<variable id="_decision_variable" name="amount" typeRef="number"/>');
  expect(dmn).not.toContain('tPrice');
});

test('a data class that is input and output has one type, data classes of the same name are numbered', () => {
  const same = generateDmn(rule('com.acme.Invoice', 'com.acme.Invoice'));
  expect(same.match(/name="tInvoice"/g)).toHaveLength(1);
  expect(same).toContain('<variable id="_decision_variable" name="invoice_discount" typeRef="tInvoice"/>');
  const namesake = object('com.other.Invoice', [
    { name: 'total', type: 'number' },
    { name: 'paid', type: 'boolean' }
  ]);
  const dmn = generateDmn(rule('com.acme.Invoice', 'com.other.Invoice', [namesake]));
  expect(dmn).toContain('<variable id="_decision_variable" name="invoice_discount" typeRef="tInvoice2"/>');
});

test('a data class that contains itself is one column where it comes again', () => {
  const person = object('com.acme.Person', [
    { name: 'name', type: 'string' },
    { name: 'parent', type: { dataClass: 'com.acme.Person' } }
  ]);
  const dmn = generateDmn(rule('com.acme.Person', 'com.acme.Discount', [person]));
  expect(dmn).toContain('<text>person.name</text>');
  expect(dmn).toContain('<inputExpression id="_table_input_2_expression" typeRef="tPerson">\n          <text>person.parent</text>');
});

test('the template reads a text and gives a text', () => {
  const dmn = generateTemplate('member-discount');
  expect(dmn).toContain('<inputData id="_input_1" name="input">');
  expect(dmn).toContain('<decision id="_decision" name="output">');
  expect(dmn).not.toContain('<itemDefinition');
});

test('the files that RuleEngineJitTest of rule-engine-test runs in the DMN engine', async () => {
  // New DMN Rule on the data classes of rule-engine-test, as the page writes it: every type the connector maps
  const repository = fileURLToPath(new URL('../../../../', import.meta.url));
  const ivyProjects = ['rule-engine', 'rule-engine-demo', 'rule-engine-editor', 'rule-engine-test'].map(project =>
    path.join(repository, project)
  );
  const dataClasses = await projectDataClasses(path.join(repository, 'rule-engine-test'), ivyProjects);
  const generated = ruleDmn(
    'generated-rule',
    'com.axonivy.utils.rule.engine.test.TestData',
    'com.axonivy.utils.rule.engine.test.Recommendation',
    dataClasses
  );
  expect(generated.withoutFields).toBeUndefined();
  await expect(generated.dmn).toMatchFileSnapshot('./fixtures/generated-rule.dmn');
  await expect(generateTemplate('template-rule')).toMatchFileSnapshot('./fixtures/template-rule.dmn');
});

test('the file is well-formed, every reference points to an element of it, every type is defined once', () => {
  for (const dmn of [invoiceDiscount, generateTemplate('member-discount')]) {
    expect(XMLValidator.validate(dmn)).toBe(true);
    const ids = [...dmn.matchAll(/ id="([^"]+)"/g)].map(([, id]) => id);
    const references = [...dmn.matchAll(/ (?:href="#|dmnElementRef="|sourceElement="|targetElement=")([^"]+)"/g)].map(([, id]) => id);
    expect(new Set(ids).size).toBe(ids.length);
    expect(references.filter(reference => !ids.includes(reference))).toEqual([]);
    const typeNames = [...dmn.matchAll(/<itemDefinition id="[^"]+" name="([^"]+)"/g)].map(([, name]) => name);
    expect(new Set(typeNames).size).toBe(typeNames.length);
  }
});

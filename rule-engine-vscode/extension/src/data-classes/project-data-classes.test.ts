import { mkdir, mkdtemp, rm, writeFile } from 'fs/promises';
import { tmpdir } from 'os';
import path from 'path';
import { afterAll, beforeAll, expect, test } from 'vitest';
import { dmnObjects } from './java-objects';
import { projectDataClasses, requiredProjects } from './project-data-classes';

let workspace = '';
const project = (name: string) => path.join(workspace, name);

const write = async (file: string, content: string) => {
  await mkdir(path.dirname(file), { recursive: true });
  await writeFile(file, content);
};

const pom = (artifactId: string, dependencies: string[] = []) =>
  `<project><groupId>com.acme</groupId><artifactId>${artifactId}</artifactId><dependencies>${dependencies
    .map(dependency => `<dependency><groupId>com.acme</groupId><artifactId>${dependency}</artifactId></dependency>`)
    .join('')}</dependencies></project>`;

const dataClass = (namespace: string, simpleName: string, fields: object[]) => JSON.stringify({ simpleName, namespace, fields });

beforeAll(async () => {
  workspace = await mkdtemp(path.join(tmpdir(), 'dmn-rule-engine-'));
  await write(path.join(project('demo'), 'pom.xml'), pom('demo', ['base']));
  await write(path.join(project('base'), 'pom.xml'), pom('base', ['shared']));
  await write(path.join(project('shared'), 'pom.xml'), pom('shared'));
  await write(path.join(project('other'), 'pom.xml'), pom('other'));
  await write(
    path.join(project('demo'), 'dataclass', 'com', 'acme', 'Invoice.d.json'),
    dataClass('com.acme', 'Invoice', [
      { name: 'orderAmount', type: 'java.math.BigDecimal' },
      { name: 'customer', type: 'com.acme.Customer' },
      { name: 'lines', type: 'List<com.acme.Line>' }
    ])
  );
  await write(path.join(project('demo'), 'dataclass', 'Broken.d.json'), '{ not json');
  await write(
    path.join(project('base'), 'dataclass', 'com', 'acme', 'Customer.d.json'),
    dataClass('com.acme', 'Customer', [{ name: 'tier' }])
  );
  await write(
    path.join(project('base'), 'dataclass', 'com', 'acme', 'Invoice.d.json'),
    dataClass('com.acme', 'Invoice', [{ name: 'old' }])
  );
  await write(
    path.join(project('shared'), 'dialog', 'com', 'acme', 'Line', 'LineData.d.json'),
    dataClass('com.acme', 'Line', [{ name: 'amount', type: 'Number' }])
  );
  await write(path.join(project('other'), 'dataclass', 'Unrelated.d.json'), dataClass('com.other', 'Unrelated', [{ name: 'x' }]));
});

afterAll(async () => {
  await rm(workspace, { recursive: true, force: true });
});

test('requiredProjects: the project, then those it requires, directly or not', async () => {
  const workspaceProjects = ['other', 'shared', 'base', 'demo'].map(project);
  expect(await requiredProjects(project('demo'), workspaceProjects)).toEqual(['demo', 'base', 'shared'].map(project));
  expect(await requiredProjects(project('other'), workspaceProjects)).toEqual([project('other')]);
});

test('projectDataClasses: the data classes and dialog data of the required projects, the first of a name wins', async () => {
  const dataClasses = await projectDataClasses(project('demo'), ['demo', 'base', 'shared', 'other'].map(project));
  expect(dataClasses.map(dataClass => dataClass.fullQualifiedName).sort()).toEqual([
    'com.acme.Customer',
    'com.acme.Invoice',
    'com.acme.Line'
  ]);
  expect(dataClasses.find(dataClass => dataClass.name === 'Invoice')?.fields.map(field => field.name)).toEqual([
    'orderAmount',
    'customer',
    'lines'
  ]);
});

test('the data classes of the files resolve into DMN objects across projects', async () => {
  const dataClasses = await projectDataClasses(project('demo'), ['demo', 'base', 'shared'].map(project));
  const objects = dmnObjects(new Map(dataClasses.map(dataClass => [dataClass.fullQualifiedName, dataClass.fields])), ['com.acme.Invoice']);
  expect(objects.get('com.acme.Invoice')?.fields).toEqual([
    { name: 'orderAmount', type: 'number' },
    { name: 'customer', type: { dataClass: 'com.acme.Customer' } },
    { name: 'lines', type: { listOf: { dataClass: 'com.acme.Line' } } }
  ]);
});

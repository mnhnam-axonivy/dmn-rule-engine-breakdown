import path from 'path';
import { expect, test } from 'vitest';
import { isIvyProjectFile, projectOf } from './project-paths';

const workspace = path.resolve('workspace');
const demo = path.join(workspace, 'demo');
const nested = path.join(demo, 'modules', 'nested');
const demoTest = path.join(workspace, 'demo-test');

test('projectOf: the innermost project that contains the file', () => {
  const projects = [demo, nested, demoTest];
  expect(projectOf(path.join(demo, 'dataclass', 'Invoice.d.json'), projects)).toBe(demo);
  expect(projectOf(path.join(nested, 'dmn'), projects)).toBe(nested);
  expect(projectOf(demoTest, projects)).toBe(demoTest);
  expect(projectOf(path.join(workspace, 'other', 'file.txt'), projects)).toBeUndefined();
});

test('isIvyProjectFile: a .ivyproject file, or a .project file of the Ivy nature', () => {
  const ivyNature = () => '<natures><nature>ch.ivyteam.ivy.project.IvyProjectNature</nature></natures>';
  expect(isIvyProjectFile('.ivyproject', () => '')).toBe(true);
  expect(isIvyProjectFile('.project', ivyNature)).toBe(true);
  expect(isIvyProjectFile('.project', () => '<natures/>')).toBe(false);
  expect(isIvyProjectFile('pom.xml', ivyNature)).toBe(false);
});

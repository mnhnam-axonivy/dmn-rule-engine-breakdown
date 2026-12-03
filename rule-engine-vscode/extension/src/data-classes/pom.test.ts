import { expect, test } from 'vitest';
import { parsePom } from './pom';

const pom = (project: string) => `<?xml version="1.0" encoding="UTF-8"?>\n<project>${project}</project>`;

test('parsePom: the project and its dependencies by groupId:artifactId', () => {
  const content = pom(`
    <parent><groupId>com.axonivy.ivy.api</groupId><artifactId>ivy-project-parent</artifactId></parent>
    <groupId>com.acme</groupId>
    <artifactId>demo</artifactId>
    <dependencies>
      <dependency><groupId>com.axonivy.ivy.api</groupId><artifactId>ivy-api</artifactId></dependency>
      <dependency><groupId>com.acme</groupId><artifactId>base</artifactId><type>iar</type></dependency>
    </dependencies>`);
  expect(parsePom(content)).toEqual({ id: 'com.acme:demo', dependencies: ['com.axonivy.ivy.api:ivy-api', 'com.acme:base'] });
});

test('parsePom: the groupId of the parent, one dependency, no project', () => {
  const content = pom(`
    <parent><groupId>com.acme</groupId></parent>
    <artifactId>base</artifactId>
    <dependencies><dependency><groupId>com.acme</groupId><artifactId>shared</artifactId></dependency></dependencies>`);
  expect(parsePom(content)).toEqual({ id: 'com.acme:base', dependencies: ['com.acme:shared'] });
  expect(parsePom(pom('<artifactId>alone</artifactId>'))).toBeUndefined();
  expect(parsePom('')).toBeUndefined();
});

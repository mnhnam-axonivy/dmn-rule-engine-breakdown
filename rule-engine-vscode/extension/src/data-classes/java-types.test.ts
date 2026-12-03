import { expect, test } from 'vitest';
import { dmnTypeOf, SUPPORTED_JAVA_TYPES } from './java-types';

const NUMBERS = ['Number', 'Byte', 'Short', 'Integer', 'Long', 'Float', 'Double', 'BigDecimal', 'BigInteger', 'int', 'double'];

test('dmnTypeOf: texts, truth values and numbers, as the engine names them', () => {
  expect(dmnTypeOf('String')).toBe('string');
  expect(dmnTypeOf('Boolean')).toBe('boolean');
  expect(dmnTypeOf('boolean')).toBe('boolean');
  expect(NUMBERS.map(dmnTypeOf)).toEqual(NUMBERS.map(() => 'number'));
});

test('dmnTypeOf: dates and times of Ivy and Java', () => {
  expect(dmnTypeOf('Date')).toBe('date');
  expect(dmnTypeOf('DateTime')).toBe('date and time');
  expect(dmnTypeOf('Time')).toBe('time');
  expect(dmnTypeOf('java.util.Date')).toBe('date and time');
  expect(dmnTypeOf('java.time.LocalDate')).toBe('date');
});

test('dmnTypeOf: lists, data classes and other types are no value', () => {
  const others = ['List<String>', 'com.acme.Number', 'java.lang.String', 'java.util.Map<String,String>', 'constructor'];
  expect(others.map(dmnTypeOf)).toEqual(others.map(() => undefined));
});

test('SUPPORTED_JAVA_TYPES: the types that have a DMN type', () => {
  expect(SUPPORTED_JAVA_TYPES).toContain('BigDecimal');
  expect(SUPPORTED_JAVA_TYPES).toContain('java.util.Date');
  expect(SUPPORTED_JAVA_TYPES).not.toContain('List<String>');
});

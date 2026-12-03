import { expect, test } from 'vitest';
import { engineTypeName, parseDataClass } from './data-class-file';

test('engineTypeName: java.lang and java.math types without their package, also in a list', () => {
  expect(engineTypeName('java.math.BigDecimal')).toBe('BigDecimal');
  expect(engineTypeName('java.lang.String')).toBe('String');
  expect(engineTypeName('List<java.lang.Integer>')).toBe('List<Integer>');
  expect(engineTypeName('java.util.List<java.math.BigDecimal>')).toBe('java.util.List<BigDecimal>');
  expect(engineTypeName('List<com.acme.Line>')).toBe('List<com.acme.Line>');
  expect(engineTypeName('java.util.Date')).toBe('java.util.Date');
  expect(engineTypeName('java.lang.reflect.Method')).toBe('java.lang.reflect.Method');
});

test('parseDataClass: a field without a type is a String', () => {
  const content = JSON.stringify({
    simpleName: 'Invoice',
    namespace: 'com.acme',
    fields: [
      { name: 'number' },
      { name: 'orderAmount', type: 'java.math.BigDecimal' },
      { name: 'lines', type: 'List<com.acme.Line>' },
      { comment: 'no name' }
    ]
  });
  expect(parseDataClass(`\uFEFF${content}`)).toEqual({
    fullQualifiedName: 'com.acme.Invoice',
    name: 'Invoice',
    namespace: 'com.acme',
    fields: [
      { name: 'number', type: 'String' },
      { name: 'orderAmount', type: 'BigDecimal' },
      { name: 'lines', type: 'List<com.acme.Line>' }
    ]
  });
});

test('parseDataClass: no data class without a simple name', () => {
  expect(parseDataClass('{ "namespace": "com.acme" }')).toBeUndefined();
  expect(parseDataClass('not json')).toBeUndefined();
  expect(parseDataClass('{ "simpleName": "Data" }')?.fullQualifiedName).toBe('Data');
});

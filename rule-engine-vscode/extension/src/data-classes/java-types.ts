import type { FeelType } from '../dmn/dmn-generator';

// A java.lang or java.math type is named without its package, as the engine names it (see data-class-file.ts); other types keep it.
// The values of a Java object; its lists and data classes are resolved in java-objects.ts.
const DMN_TYPES = new Map<string, FeelType>([
  ['String', 'string'],
  ['Boolean', 'boolean'],
  ['boolean', 'boolean'],
  ['Number', 'number'],
  ['Byte', 'number'],
  ['Short', 'number'],
  ['Integer', 'number'],
  ['Long', 'number'],
  ['Float', 'number'],
  ['Double', 'number'],
  ['BigDecimal', 'number'],
  ['BigInteger', 'number'],
  ['byte', 'number'],
  ['short', 'number'],
  ['int', 'number'],
  ['long', 'number'],
  ['float', 'number'],
  ['double', 'number'],
  ['Date', 'date'],
  ['DateTime', 'date and time'],
  ['Time', 'time'],
  ['java.util.Date', 'date and time'],
  ['java.time.LocalDate', 'date'],
  ['java.time.LocalDateTime', 'date and time'],
  ['java.time.LocalTime', 'time']
]);

export const SUPPORTED_JAVA_TYPES = [...DMN_TYPES.keys()];

export const dmnTypeOf = (fieldType: string) => DMN_TYPES.get(fieldType);

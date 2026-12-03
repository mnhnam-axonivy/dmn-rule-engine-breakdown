import type { FeelType } from './dmn-generator';

// The DMN standard

/** DMN 1.5 (OMG, 2023-03-24): the XML namespaces of a .dmn file. */
export const DMN_NAMESPACES = {
  model: 'https://www.omg.org/spec/DMN/20230324/MODEL/',
  dmndi: 'https://www.omg.org/spec/DMN/20230324/DMNDI/',
  // DMN 1.5 still uses the diagram namespaces of DMN 1.2
  dc: 'http://www.omg.org/spec/DMN/20180521/DC/',
  di: 'http://www.omg.org/spec/DMN/20180521/DI/'
};

/** Expressions and types are written in FEEL, the expression language of DMN. */
export const FEEL = 'https://www.omg.org/spec/DMN/20230324/FEEL/';

/** The first matching row gives the result: the placeholder row at the bottom applies only when no row above matches. */
export const HIT_POLICY = 'FIRST';

/** In a decision table, "-" accepts any input value. */
export const ANY_VALUE = '-';

/** A FEEL value per type, for the outputs of the placeholder row. */
const DEFAULT_VALUES = new Map<string, string>([
  ['string', '""'],
  ['number', '0'],
  ['boolean', 'false']
] satisfies [FeelType, string][]);

/** The other types, dates, lists and data classes, have no value yet. */
export const defaultValue = (typeRef: string) => DEFAULT_VALUES.get(typeRef) ?? 'null';

// Our choices: the standard does not fix these

/** The tool that wrote the file. */
export const EXPORTER = 'Axon Ivy';

/** The namespace of a model only has to be a URI. */
export const modelNamespace = (model: string) => `https://axonivy.com/dmn/${model}`;

/** The name of the model's only diagram. */
export const DIAGRAM_NAME = 'Default diagram';

/** The column of the decision table for a note on each row. */
export const ANNOTATION_COLUMN = 'Description';

/** Element ids only have to be unique in the file. The diagram refers to the elements by them. */
export const DECISION_ID = '_decision';
export const typeId = (index: number) => `_type_${index + 1}`;
export const inputId = (index: number) => `_input_${index + 1}`;
export const requirementId = (index: number) => `_requirement_${index + 1}`;
export const shapeId = (elementId: string) => `${elementId}_shape`;

/** The attributes of an XML element, as fast-xml-parser expects them: with the prefix @_. */
export const attributes = (values: Record<string, string | number | boolean>) =>
  Object.fromEntries(Object.entries(values).map(([name, value]) => [`@_${name}`, value]));

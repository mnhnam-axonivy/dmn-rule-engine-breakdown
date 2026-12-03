import { XMLBuilder } from 'fast-xml-parser';
import { diagram } from './dmn-diagram';
import {
  ANNOTATION_COLUMN,
  ANY_VALUE,
  attributes,
  DECISION_ID,
  defaultValue,
  DMN_NAMESPACES,
  EXPORTER,
  FEEL,
  HIT_POLICY,
  inputId,
  modelNamespace,
  requirementId,
  typeId
} from './dmn-format';
import { decisionName, objectName, onlyOutput } from './dmn-names';
import { DmnTypes, type ItemDefinition } from './dmn-types';

export type FeelType = 'string' | 'number' | 'boolean' | 'date' | 'time' | 'date and time';
/** A value, a data class by its full qualified name, or a list. */
export type DmnType = FeelType | { dataClass: string } | { listOf: DmnType };
export type DmnField = { name: string; type: DmnType };
export type DmnObject = { dataClass: string; fullQualifiedName: string; fields: DmnField[] };
/** The input and the output data class by their full qualified names, and every data class their fields lead to. */
export type DmnRule = { model: string; input: string; output: string; objects: DmnObject[]; description: string };

type Variable = { name: string; typeRef: string };
/** One decision with its table, the input data it reads and the types they need. An input column is named by its expression. */
type DecisionModel = {
  model: string;
  description: string;
  itemDefinitions: ItemDefinition[];
  inputData: Variable[];
  decision: Variable;
  inputColumns: Variable[];
  outputColumns: Variable[];
};

const xmlBuilder = new XMLBuilder({ ignoreAttributes: false, format: true, suppressEmptyNode: true, suppressBooleanAttributes: false });

const itemDefinitions = (definitions: ItemDefinition[]) =>
  definitions.map((definition, index) =>
    'collectionOf' in definition
      ? { ...attributes({ id: typeId(index), name: definition.name, isCollection: true }), typeRef: definition.collectionOf }
      : {
          ...attributes({ id: typeId(index), name: definition.name, isCollection: false }),
          itemComponent: definition.components.map((component, componentIndex) => ({
            ...attributes({ id: `${typeId(index)}_${componentIndex + 1}`, name: component.name, isCollection: false }),
            typeRef: component.typeRef
          }))
        }
  );

const inputData = (inputs: Variable[]) =>
  inputs.map((input, index) => ({
    ...attributes({ id: inputId(index), name: input.name }),
    variable: attributes({ id: `${inputId(index)}_variable`, name: input.name, typeRef: input.typeRef })
  }));

const decisionTable = (inputs: Variable[], outputs: Variable[]) => ({
  ...attributes({ id: '_table', hitPolicy: HIT_POLICY }),
  input: inputs.map((input, index) => ({
    ...attributes({ id: `_table_input_${index + 1}`, label: input.name }),
    inputExpression: { ...attributes({ id: `_table_input_${index + 1}_expression`, typeRef: input.typeRef }), text: input.name }
  })),
  // a single output gets its type from the decision
  output: outputs.map((output, index) =>
    attributes(
      onlyOutput(outputs)
        ? { id: `_table_output_${index + 1}`, label: output.name }
        : { id: `_table_output_${index + 1}`, name: output.name, typeRef: output.typeRef }
    )
  ),
  annotation: attributes({ name: ANNOTATION_COLUMN }),
  rule: {
    ...attributes({ id: '_rule' }),
    inputEntry: inputs.map((_, index) => ({ ...attributes({ id: `_rule_input_${index + 1}` }), text: ANY_VALUE })),
    outputEntry: outputs.map((output, index) => ({
      ...attributes({ id: `_rule_output_${index + 1}` }),
      text: defaultValue(output.typeRef)
    })),
    annotationEntry: { text: 'Placeholder: matches everything. Add your rules above this one.' }
  }
});

const writeDmn = (dmn: DecisionModel) => {
  const definitions = {
    ...attributes({
      xmlns: DMN_NAMESPACES.model,
      'xmlns:dmndi': DMN_NAMESPACES.dmndi,
      'xmlns:dc': DMN_NAMESPACES.dc,
      'xmlns:di': DMN_NAMESPACES.di,
      id: '_definitions',
      name: dmn.model,
      namespace: modelNamespace(dmn.model),
      expressionLanguage: FEEL,
      typeLanguage: FEEL,
      exporter: EXPORTER
    }),
    description: dmn.description,
    itemDefinition: itemDefinitions(dmn.itemDefinitions),
    inputData: inputData(dmn.inputData),
    decision: {
      ...attributes({ id: DECISION_ID, name: dmn.decision.name }),
      variable: attributes({ id: `${DECISION_ID}_variable`, name: dmn.decision.name, typeRef: dmn.decision.typeRef }),
      informationRequirement: dmn.inputData.map((_, index) => ({
        ...attributes({ id: requirementId(index) }),
        requiredInput: attributes({ href: `#${inputId(index)}` })
      })),
      decisionTable: decisionTable(dmn.inputColumns, dmn.outputColumns)
    },
    'dmndi:DMNDI': diagram(dmn.inputData.length)
  };
  return xmlBuilder.build({ '?xml': attributes({ version: '1.0', encoding: 'UTF-8' }), definitions }) as string;
};

/** A column per value, down through the data classes: invoice.customer.tier. A list, or a data class met again, is one column. */
const inputColumns = (types: DmnTypes, fullQualifiedName: string, path: string, visited: string[]): Variable[] =>
  types.object(fullQualifiedName).fields.flatMap(field => {
    const expression = `${path}.${field.name}`;
    const type = field.type;
    if (typeof type !== 'string' && 'dataClass' in type && !visited.includes(type.dataClass)) {
      return inputColumns(types, type.dataClass, expression, [...visited, type.dataClass]);
    }
    return [{ name: expression, typeRef: types.typeRef(type) }];
  });

/**
 * The input data class is one input data, typed by its data class. The output data class types the result of the
 * decision, with a column per field; a single output is the result itself.
 */
export const generateDmn = ({ model, input, output, objects, description }: DmnRule) => {
  const types = new DmnTypes(new Map(objects.map(object => [object.fullQualifiedName, object])));
  const inputName = objectName(types.object(input).dataClass);
  const inputType = types.typeRef({ dataClass: input });
  const outputFields = types.object(output).fields;
  const outputColumns = outputFields.map(field => ({ name: field.name, typeRef: types.typeRef(field.type) }));
  const decisionType = onlyOutput(outputColumns)?.typeRef ?? types.typeRef({ dataClass: output });
  return writeDmn({
    model,
    description,
    itemDefinitions: types.definitions,
    inputData: [{ name: inputName, typeRef: inputType }],
    decision: { name: decisionName(model, inputName, outputFields), typeRef: decisionType },
    inputColumns: inputColumns(types, input, inputName, [input]),
    outputColumns
  });
};

/** A table that reads a text and gives a text, to be renamed in the DMN editor. */
export const generateTemplate = (model: string) =>
  writeDmn({
    model,
    description: 'Rename the input and the output, then add your rules.',
    itemDefinitions: [],
    inputData: [{ name: 'input', typeRef: 'string' }],
    decision: { name: 'output', typeRef: 'string' },
    inputColumns: [{ name: 'input', typeRef: 'string' }],
    outputColumns: [{ name: 'output', typeRef: 'string' }]
  });

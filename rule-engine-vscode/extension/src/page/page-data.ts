import type { DataClass } from '../data-classes/data-class-file';
import { dmnObjects, type JavaField } from '../data-classes/java-objects';
import { generateDmn } from '../dmn/dmn-generator';
import type { PageDataClass } from './page-protocol';

const javaTypes = (dataClasses: DataClass[]) =>
  new Map<string, JavaField[]>(dataClasses.map(dataClass => [dataClass.fullQualifiedName, dataClass.fields]));

/** List<com.acme.Line> is List<Line>. */
export const simpleTypeName = (type: string) => type.replace(/(?:[\w$]+\.)+([\w$]+)/g, '$1');

/** The data classes sorted by name; a field is used when it can be a column, as the DMN file is written. */
export const pageDataClasses = (dataClasses: DataClass[]): PageDataClass[] => {
  const types = javaTypes(dataClasses);
  return dataClasses
    .map(({ fullQualifiedName, name, namespace, fields }) => {
      const usedFields = new Set(
        dmnObjects(types, [fullQualifiedName])
          .get(fullQualifiedName)
          ?.fields.map(field => field.name)
      );
      return {
        fullQualifiedName,
        name,
        namespace,
        fields: fields.map(field => ({ name: field.name, type: simpleTypeName(field.type), used: usedFields.has(field.name) }))
      };
    })
    .sort((first, second) => first.name.localeCompare(second.name) || first.namespace.localeCompare(second.namespace));
};

/** The DMN file of the rule, or the data class without a field that can be a column. */
export const ruleDmn = (model: string, input: string, output: string, dataClasses: DataClass[]) => {
  const objects = dmnObjects(javaTypes(dataClasses), [input, output]);
  const withoutFields = [input, output].find(dataClass => !objects.has(dataClass));
  if (withoutFields) {
    return { withoutFields };
  }
  const description = `Created with New DMN Rule. Input: ${input}. Output: ${output}.`;
  return { dmn: generateDmn({ model, input, output, objects: [...objects.values()], description }) };
};

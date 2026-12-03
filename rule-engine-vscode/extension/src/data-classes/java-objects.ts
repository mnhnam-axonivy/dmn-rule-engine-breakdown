import type { DmnObject, DmnType } from '../dmn/dmn-generator';
import { dmnTypeOf } from './java-types';

/** A field with its type as the engine names it, e.g. BigDecimal, com.acme.Customer or List<com.acme.Line>. */
export type JavaField = { name: string; type: string };

const LISTS = ['List', 'java.util.List'];

/** List<com.acme.Line> holds com.acme.Line. */
export const listElement = (type: string) => {
  const start = type.indexOf('<');
  return start > 0 && type.endsWith('>') && LISTS.includes(type.slice(0, start)) ? type.slice(start + 1, -1) : undefined;
};

const simpleName = (fullQualifiedName: string) => fullQualifiedName.slice(fullQualifiedName.lastIndexOf('.') + 1);

/**
 * The data classes of the roots as DMN objects, with every data class their fields lead to: values, lists and data
 * classes, as deep as they go. A field of another type, or of a data class without such fields, is left out.
 */
export const dmnObjects = (javaTypes: Map<string, JavaField[]>, roots: string[]) => {
  const objects = new Map<string, DmnObject>();
  const resolving = new Set<string>();

  const resolveObject = (fullQualifiedName: string): DmnObject | undefined => {
    const known = objects.get(fullQualifiedName);
    if (known || !javaTypes.has(fullQualifiedName)) {
      return known;
    }
    const object: DmnObject = { dataClass: simpleName(fullQualifiedName), fullQualifiedName, fields: [] };
    objects.set(fullQualifiedName, object);
    resolving.add(fullQualifiedName);
    object.fields = (javaTypes.get(fullQualifiedName) ?? []).flatMap(field => {
      const type = resolveType(field.type);
      return type ? [{ name: field.name, type }] : [];
    });
    resolving.delete(fullQualifiedName);
    if (object.fields.length === 0) {
      objects.delete(fullQualifiedName);
      return undefined;
    }
    return object;
  };

  const resolveType = (type: string): DmnType | undefined => {
    const value = dmnTypeOf(type);
    if (value) {
      return value;
    }
    const element = listElement(type);
    if (element !== undefined) {
      const listOf = resolveType(element);
      return listOf && { listOf };
    }
    // a data class that is being resolved contains this field, so it has a field
    return resolving.has(type) || resolveObject(type) ? { dataClass: type } : undefined;
  };

  roots.forEach(resolveObject);
  return objects;
};

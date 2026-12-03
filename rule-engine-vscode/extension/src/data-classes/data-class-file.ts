import { type JavaField, listElement } from './java-objects';

/** A data class of a .d.json file, its field types as the engine names them. */
export type DataClass = { fullQualifiedName: string; name: string; namespace: string; fields: JavaField[] };

const PACKAGES_LEFT_OUT = ['java.lang.', 'java.math.'];

/** A java.lang or java.math type without its package, also as element of a list: java.math.BigDecimal is BigDecimal. */
export const engineTypeName = (type: string): string => {
  const element = listElement(type);
  if (element !== undefined) {
    return `${type.slice(0, type.indexOf('<'))}<${engineTypeName(element)}>`;
  }
  const leftOut = PACKAGES_LEFT_OUT.find(prefix => type.startsWith(prefix) && !type.slice(prefix.length).includes('.'));
  return leftOut ? type.slice(leftOut.length) : type;
};

const isRecord = (value: unknown): value is Record<string, unknown> => typeof value === 'object' && value !== null;

const parseJson = (content: string): unknown => {
  try {
    return JSON.parse(content.replace(/^\uFEFF/, ''));
  } catch {
    return undefined;
  }
};

/** A field without a type is a String, as in the data class editor. */
export const parseDataClass = (content: string): DataClass | undefined => {
  const json = parseJson(content);
  if (!isRecord(json) || typeof json.simpleName !== 'string') {
    return undefined;
  }
  const namespace = typeof json.namespace === 'string' ? json.namespace : '';
  const fields = Array.isArray(json.fields) ? json.fields : [];
  return {
    fullQualifiedName: namespace ? `${namespace}.${json.simpleName}` : json.simpleName,
    name: json.simpleName,
    namespace,
    fields: fields.flatMap(field =>
      isRecord(field) && typeof field.name === 'string'
        ? [{ name: field.name, type: engineTypeName(typeof field.type === 'string' ? field.type : 'String') }]
        : []
    )
  };
};

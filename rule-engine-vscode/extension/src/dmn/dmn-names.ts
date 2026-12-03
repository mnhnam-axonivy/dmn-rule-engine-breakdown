const decapitalize = (text: string) => text.charAt(0).toLowerCase() + text.slice(1);

/** The input data of a data class: Invoice becomes invoice. */
export const objectName = (dataClass: string) => decapitalize(dataClass);

export const onlyOutput = <T>(outputs: T[]) => (outputs.length === 1 ? outputs[0] : undefined);

/** Like its single output, otherwise like the model, but never like its input. */
export const decisionName = (model: string, input: string, outputs: { name: string }[]) => {
  const name = onlyOutput(outputs)?.name ?? model.replace(/[.-]/g, '_');
  return name === input ? `${name}Result` : name;
};

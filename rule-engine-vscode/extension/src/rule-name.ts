/** Letters, digits and underscores, separated by single dots or dashes: the rule of the Designer for artifact ids. */
export const isRuleName = (name: string) => /^\w+([.-]\w+)*$/.test(name);

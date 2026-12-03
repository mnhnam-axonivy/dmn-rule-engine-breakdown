import { XMLParser } from 'fast-xml-parser';

/** A Maven project by its groupId:artifactId, and those of its dependencies. */
export type PomProject = { id: string; dependencies: string[] };

const parser = new XMLParser({ isArray: name => name === 'dependency' });

const text = (value: unknown) => (typeof value === 'string' && value.trim() ? value.trim() : undefined);

const idOf = (groupId: unknown, artifactId: unknown) => {
  const group = text(groupId);
  const artifact = text(artifactId);
  return group && artifact ? `${group}:${artifact}` : undefined;
};

/** The groupId of a project may come from its parent. */
export const parsePom = (content: string): PomProject | undefined => {
  let project;
  try {
    project = parser.parse(content)?.project;
  } catch {
    return undefined;
  }
  const id = idOf(project?.groupId ?? project?.parent?.groupId, project?.artifactId);
  if (!id) {
    return undefined;
  }
  const dependencies: unknown[] = project?.dependencies?.dependency ?? [];
  return {
    id,
    dependencies: dependencies.flatMap(dependency => {
      const dependencyId = idOf((dependency as { groupId?: unknown })?.groupId, (dependency as { artifactId?: unknown })?.artifactId);
      return dependencyId ? [dependencyId] : [];
    })
  };
};

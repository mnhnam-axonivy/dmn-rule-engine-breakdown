import { readdir, readFile } from 'fs/promises';
import path from 'path';
import { type DataClass, parseDataClass } from './data-class-file';
import { parsePom } from './pom';

const DATA_CLASS_FOLDERS = ['dataclass', 'dialog'];

const readText = async (file: string) => {
  try {
    return await readFile(file, 'utf8');
  } catch {
    return undefined;
  }
};

/** The project, then the workspace projects it requires, directly or not, by the dependencies of their pom.xml. */
export const requiredProjects = async (project: string, workspaceProjects: string[]) => {
  const projects = [...new Set([project, ...workspaceProjects])];
  const poms = new Map(
    (
      await Promise.all(
        projects.map(async directory => {
          const pom = parsePom((await readText(path.join(directory, 'pom.xml'))) ?? '');
          return pom ? [[directory, pom] as const] : [];
        })
      )
    ).flat()
  );
  const directoryById = new Map([...poms].map(([directory, pom]) => [pom.id, directory]));
  const required = [project];
  for (let index = 0; index < required.length; index++) {
    for (const dependency of poms.get(required[index] ?? '')?.dependencies ?? []) {
      const directory = directoryById.get(dependency);
      if (directory && !required.includes(directory)) {
        required.push(directory);
      }
    }
  }
  return required;
};

const dataClassFiles = async (project: string) => {
  const files = await Promise.all(
    DATA_CLASS_FOLDERS.map(async folder => {
      const directory = path.join(project, folder);
      try {
        const entries = await readdir(directory, { recursive: true, encoding: 'utf8' });
        return entries.filter(entry => entry.endsWith('.d.json')).map(entry => path.join(directory, entry));
      } catch {
        return [];
      }
    })
  );
  return files.flat();
};

/**
 * The data classes of the project and of the workspace projects it requires, the first one of a name wins. A project
 * that is only a packed .iar is not read.
 */
export const projectDataClasses = async (project: string, workspaceProjects: string[]) => {
  const dataClasses = new Map<string, DataClass>();
  for (const directory of await requiredProjects(project, workspaceProjects)) {
    for (const file of await dataClassFiles(directory)) {
      const dataClass = parseDataClass((await readText(file)) ?? '');
      if (dataClass && !dataClasses.has(dataClass.fullQualifiedName)) {
        dataClasses.set(dataClass.fullQualifiedName, dataClass);
      }
    }
  }
  return [...dataClasses.values()];
};

import fs from 'fs';
import path from 'path';
import { workspace } from 'vscode';
import { isIvyProjectFile } from './project-paths';

/** The directories of the Axon Ivy projects of the workspace. */
export const ivyProjects = async () => {
  const projectFiles = await workspace.findFiles('**/{.ivyproject,.project}', '**/{node_modules,target}/**');
  const projects = projectFiles
    .filter(file => isIvyProjectFile(path.basename(file.fsPath), () => fs.readFileSync(file.fsPath, 'utf8')))
    .map(file => path.dirname(file.fsPath));
  return [...new Set(projects)].sort();
};

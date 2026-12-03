import fs from 'fs';
import path from 'path';
import { l10n, Uri, window, workspace } from 'vscode';
import { generateTemplate } from './dmn/dmn-generator';
import { ivyProjects } from './ivy-projects';
import type { RuleFile } from './page/dmn-rule-page';
import { projectOf } from './project-paths';
import { isRuleName } from './rule-name';

export const NEW_DMN_RULE_COMMAND = 'dmnRuleEngine.newDmnRule';

const DMN_FOLDER = 'dmn';

const dmnRuleUri = (project: string, name: string) => Uri.joinPath(Uri.file(project), DMN_FOLDER, `${name}.dmn`);

const validateName = (project: string, name: string) => {
  if (!isRuleName(name)) {
    return l10n.t('Only letters, digits, and underscores are allowed -- Separate by single "." or "-" -- No spaces -- Cannot be empty');
  }
  const rule = dmnRuleUri(project, name);
  return fs.existsSync(rule.fsPath) ? l10n.t('A DMN rule with this name already exists: {0}', workspace.asRelativePath(rule)) : undefined;
};

/** The project of the file chosen in the explorer, otherwise one picked from those of the workspace. */
const chooseProject = async (selected?: Uri) => {
  const projects = await ivyProjects();
  const selectedProject = selected && projectOf(selected.fsPath, projects);
  if (selectedProject) {
    return selectedProject;
  }
  const picked = await window.showQuickPick(
    projects.map(project => ({ label: path.basename(project), description: project, project })),
    { title: l10n.t('New DMN Rule'), placeHolder: l10n.t('Select one of the available projects') }
  );
  return picked?.project;
};

/** Writes dmn/<name>.dmn into the project with a default table, then opens the page to choose its data classes. */
export const newDmnRule = async (selected: unknown, openPage: (rule: RuleFile) => void) => {
  const project = await chooseProject(selected instanceof Uri ? selected : undefined);
  if (!project) {
    return;
  }
  const name = await window.showInputBox({
    title: l10n.t('New DMN Rule'),
    placeHolder: l10n.t('Enter a rule name, e.g. member-discount'),
    validateInput: typed => validateName(project, typed)
  });
  if (!name) {
    return;
  }
  const rule = dmnRuleUri(project, name);
  await workspace.fs.createDirectory(Uri.joinPath(Uri.file(project), DMN_FOLDER));
  await workspace.fs.writeFile(rule, new TextEncoder().encode(generateTemplate(name)));
  openPage({ uri: rule, model: name, project });
};

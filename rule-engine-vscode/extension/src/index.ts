import { commands, type ExtensionContext } from 'vscode';
import { Messenger } from 'vscode-messenger';
import { NEW_DMN_RULE_COMMAND, newDmnRule } from './new-dmn-rule';
import { openDmnRulePage } from './page/dmn-rule-page';

export const activate = (context: ExtensionContext) => {
  const messenger = new Messenger({ ignoreHiddenViews: false });
  context.subscriptions.push(
    commands.registerCommand(NEW_DMN_RULE_COMMAND, (selected?: unknown) =>
      newDmnRule(selected, rule => openDmnRulePage(context, messenger, rule))
    )
  );
};

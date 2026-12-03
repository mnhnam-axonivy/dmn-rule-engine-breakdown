import type { NotificationType, RequestType } from 'vscode-messenger-common';

// keep in sync with webviews/dmn-rule-page/src/protocol.ts

/** A field with its type without packages; used when it can be a column of the decision table. */
export type PageField = { name: string; type: string; used: boolean };
export type PageDataClass = { fullQualifiedName: string; name: string; namespace: string; fields: PageField[] };
export type PageData = { model: string; dataClasses: PageDataClass[] };
/** The input and the output data class by their full qualified names. */
export type Selection = { input: string; output: string };
export type ApplyResult = { error?: string };

export const PageDataRequest: RequestType<void, PageData> = { method: 'dmnRulePage/data' };
export const ApplyRequest: RequestType<Selection, ApplyResult> = { method: 'dmnRulePage/apply' };
export const SkipNotification: NotificationType<void> = { method: 'dmnRulePage/skip' };

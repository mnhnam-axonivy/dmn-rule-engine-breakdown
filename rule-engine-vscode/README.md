# DMN Rule Engine for VS Code

A VS Code extension for DMN rules in Axon Ivy projects, next to the Axon Ivy Designer: **New DMN Rule** creates a decision table whose inputs and outputs come from the data classes of the project. What it does for its users is in [extension/README.md](extension/README.md), its page in the `.vsix`.

| Folder                   | Content                                                                                                                                                                                                  |
| ------------------------ | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `extension`              | The extension: New DMN Rule, the data classes of a project, the DMN file                                                                                                                                 |
| `webviews/dmn-rule-page` | The page to choose the data classes, a React webview built into `extension/dist/webviews/dmn-rule-page`. The extension finds the files of its `index.html` by the `build.manifest.json` that vite writes |

The extension reads the data classes and tells the page which fields become columns, so the page needs no engine.

## The data classes

`extension/src/data-classes` reads the data classes from the files, without the engine: the `.d.json` files under `dataclass` and `dialog` of the project and of the workspace projects it requires, found by the dependencies of their `pom.xml`. A project that is only a packed `.iar` is not read. A field without a type is a String, and a `java.lang` or `java.math` type is named without its package, as the engine names it.

## The DMN file

`extension/src/dmn` writes a DMN 1.5 file with one decision table, hit policy FIRST and a placeholder row:

- The input data class is one input data, e.g. `invoice` of type `tInvoice`, with a column per value down through the data classes it contains: `invoice.customer.tier`. A list, or a data class met again, is one column.
- The output data class types the result of the decision, with a column per field. A single output field is the result itself.
- Each data class is a type with a component per field, each list a collection type: `tInvoiceLineList`. Values are texts, numbers, truth values, dates and times.

## Development

The Node.js of `.nvmrc` and pnpm, in this folder: the extension and its page are a pnpm workspace of their own, beside the Ivy projects of the repository. The layout, the scripts and the settings follow [vscode-designer](https://github.com/axonivy/vscode-designer).

| Command            | What it does                                                                                                                                            |
| ------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `pnpm install`     | Installs the dependencies; `@axonivy` packages come from `npmjs-registry.ivyteam.ch`                                                                    |
| `pnpm run build`   | Builds the extension and its page into `extension/dist`                                                                                                 |
| `pnpm run test`    | Runs the tests of the extension and runs them again on every change                                                                                     |
| `pnpm run check`   | Type check, lint, format check, tests and the check of the texts, as the CI: lint into `eslint.xml`, tests into `extension/report.xml` when `CI` is set |
| `pnpm run i18n`    | Adds the missing keys to the translations and fills them                                                                                                |
| `pnpm run package` | Builds for production and packages `extension/dmn-rule-engine-<version>.vsix`                                                                           |

**Run Extension** in VS Code (F5), with the root of the repository open, builds the page, watches the extension and starts a window with this extension and the installed Designer.

`extension/src/dmn/fixtures` holds files of the generator that `RuleEngineJitTest` of `rule-engine-test` runs in the DMN engine of the connector. `dmn-generator.test.ts` writes them when they are missing and fails when the generator writes something else: delete them, or run `pnpm exec vitest run -u` in `extension`, to write them again.

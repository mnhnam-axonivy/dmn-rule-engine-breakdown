# Axon Ivy Rules Engine

Replacement of the built-in Drools engine of Axon Ivy: DMN rules are evaluated by a DMN engine of Apache KIE and are
used in processes through the program element **Business Rule Task**. The engine is the JIT executor inside the Ivy
Engine, or an external one at a URL: the JIT executor in a container, or a decision service built from the `.dmn`
files. A VS Code extension beside the Axon Ivy Designer creates the rules from the data classes of a project.

User documentation: [rule-engine-product/README.md](rule-engine-product/README.md).

```
 Axon Ivy Engine                                                    Docker (docker-examples)
 ┌─────────────────────────────────────────────────────────┐
 │ Ivy project              rule-engine connector          │  REST  ┌───────────────────────────┐
 │   dmn/*.dmn                versions: files of the app   │ ─────► │ JIT executor              │
 │   process with             client, mapping              │        │ /jitdmn/dmnresult         │
 │   Business Rule Task ───►    │                          │        └───────────────────────────┘
 │                              ├─ rule-engine-jit in the  │  REST  ┌───────────────────────────┐
 │                              │  app: JIT executor here  │ ─────► │ DMN engine: decision      │
 │                              └─ else RuleEngine.Url ────┼──────► │ service of the .dmn files │
 │                                                         │        │ /{model}/dmnresult        │
 └─────────────────────────────────────────────────────────┘        └───────────────────────────┘
```

## Modules

| Module | Content |
| --- | --- |
| [rule-engine](rule-engine) | Ivy connector: program element `BusinessRuleTask`, the versions of the models in the file area of the application (`VersionStore`), clients of the DMN engines, mapping, Java API `RuleEngine`. No jar of Apache KIE. |
| [rule-engine-jit](rule-engine-jit) | The DMN engine of the Kogito JIT executor inside the Ivy Engine, with the jars of Apache KIE (27 MB). Without it in the application, the connector uses the external engine at `RuleEngine.Url`. |
| [rule-engine-editor](rule-engine-editor) | The DMN editor dialog `RuleEditor` with the Apache KIE DMN editor (11 MB), for the Portal and any process. A project of its own beside the connector, which it requires: deploy it where rules are changed in the browser. |
| [rule-engine-demo](rule-engine-demo) | The demo: an invoice whose discounts are decided by `dmn/invoice-discount.dmn`, a model as New DMN Rule creates it: the whole invoice in, its lines included, and one result out. A page to change the invoice and see the rule that decided. |
| [rule-engine-test](rule-engine-test) | Tests of the connector: with a mocked DMN engine and with the real one. |
| [rule-engine-product](rule-engine-product) | Market product: README, product.json. |
| [rule-engine-vscode](rule-engine-vscode) | The VS Code extension beside the Axon Ivy Designer: **New DMN Rule** writes a decision table from data classes of the project. A pnpm workspace, not a Maven module, see its [README](rule-engine-vscode/README.md). |
| [docker-examples](docker-examples) | The external DMN engines in Docker: the JIT executor of Apache KIE, and a decision service built from the `.dmn` files of a project. Not Maven modules, see its [README](docker-examples/README.md). |

## Run it

The connector finds its DMN engine when it is used, see [The DMN engines](#the-dmn-engines). The demo requires
`rule-engine-jit`, so it runs inside the Ivy Engine: `rule-engine-jit` depends on the DMN engine of the Kogito JIT
executor, Apache KIE 10.2.0 (`kie-dmn-core`, `kie-dmn-validation`), the same release as the DMN editor. Its Maven
build puts the jars into `target/lib/mvn-deps` and the `.iar` of the project.

Build `rule-engine-jit` once, `mvn package -pl rule-engine,rule-engine-jit`, so the Designer finds the jars. Then
import `rule-engine`, `rule-engine-jit`, `rule-engine-demo` and `rule-engine-editor` into the Designer and start
`InvoicePricingDemo/start.ivp`: an invoice
with six lines and its discounts, decided by the rules. Change the customer tier, a quantity or a category and click
**Apply rules**. Change the rules in the Portal or in the editor dialog of `rule-engine-editor`, or change the `.dmn`
file of the project, and apply them again.

The engine evaluates every decision of the model. A decision whose inputs are missing fails without harming the
others; the connector only looks at the decision it asked for.

## Build and test

Java 25 and Maven. The Ivy modules are built with the project-build-plugin, which runs the tests in an Ivy engine.
The DMN editor of Apache KIE, `dist/index.js` of `@kie-tools/dmn-editor-standalone` as released, is committed in
`rule-engine-editor/webContent/resources/js/dmn-editor-standalone-<version>/dmn-editor.js`, so no build downloads it and the
Designer serves it too. To upgrade, put the file of the new release (`npm pack
@kie-tools/dmn-editor-standalone@<version>`) into a folder with the new version and change the folder in
`RuleEditor.xhtml`.

| Command | What runs |
| --- | --- |
| `mvn verify` | The tests of the connector (versions and their life cycle in the file area, Business Rule Task, evaluation of a version, Portal bridge, bundled editor) with a mocked DMN engine, and `RuleEngineJitTest`: the demo invoice and the test processes with the real DMN engine, including a rule changed and an input added as in the Portal, and the files New DMN Rule writes. |
| `RULE_ENGINE_CONTAINERS=true mvn verify` | Also `RuleEngineContainerTest`, against the DMN engines of `docker-examples`, started before: the JIT executor and the DMN engine are found and evaluate the demo model, and the demo runs with the DMN engine. `RULE_ENGINE_JIT_URL` and `RULE_ENGINE_DMN_URL` change their URLs. |
| `pnpm run check` in `rule-engine-vscode` | The VS Code extension, with Node.js 24 and pnpm: type check, lint, format check, tests and the check of the texts. `pnpm run package` builds its `.vsix`. |

`RuleEngineJitTest` and `TestBusinessRuleTask` read the files of the generator of the extension from
`rule-engine-vscode/extension/src/dmn/fixtures`; its test `dmn-generator.test.ts` writes them, `generated-rule.dmn` from
the data classes `TestData` and `Recommendation` of `rule-engine-test`. After a change of the generator or of these
data classes, run its tests, then `mvn verify`.

CI: `.github/workflows/ci.yml` builds the Ivy projects with the shared build of the Axon Ivy Market,
`.github/workflows/vscode.yml` checks and packages the extension when `rule-engine-vscode` changes, and
`.github/workflows/docker-examples.yml` builds and starts the DMN engines of `docker-examples` and checks them with
`docker-examples/smoke-test.sh` when they or the models of the demo change.

A Maven build rewrites the `target` folders of the projects that a running Designer uses: stop the engine of the
Designer first, or it redeploys the application.

## Packages of the connector

Like Smart Workflow: a package per feature with its API, the details in `internal`, the data types in `entity`.
Everything is under `com.axonivy.utils.rule.engine`.

| Package | Content |
| --- | --- |
| (root) | `BusinessRuleTask`, the program element; `RuleEngine`, the Java API; `RuleEngineConfig` |
| `engine` | The DMN engines: `EngineKind`, `RuleEngineClient`, `DmnEngine` (a JIT executor), `DecisionService`, their result, findings and exceptions; in `internal` how they are found and called |
| `evaluation` | `Evaluator`: evaluates a stored version, or the model of a decision service |
| `version` | `VersionStore` and `ModelDeployer`: the versions in the file area and their life cycle |
| `dmn` | What a `.dmn` file declares, the files of the projects, field changes and types that are not supported |
| `mapping` | Process data and DMN values: types, conversion, fields found by name |
| `portal` | `RuleManagement`, the bridge to the Portal |
| `program/internal` | The Business Rule Task: its mask, its configuration (`Conf`), input and result mapping |
| `utils` | `JsonUtils`, `IvyVar` |

## The DMN engines

`RuleEngine.client()` finds the engine of the application (`engine.internal.Engines`):

| Engine | When | Rules at runtime |
| --- | --- | --- |
| The JIT executor inside the Ivy Engine (`INTERNAL_JIT`) | The application has the project `rule-engine-jit`; `RuleEngine.Url` is not used. | Edited, stored as versions, activated |
| The JIT executor at `RuleEngine.Url` (`EXTERNAL_JIT`) | Else, and the engine answers `POST /jitdmn/validate`. | Edited, stored as versions, activated |
| A decision service at `RuleEngine.Url` (`EXTERNAL_RUNTIME`) | Else, and the engine has no `/jitdmn` (404). | Not changed: it holds its models |

- `rule-engine` cannot see the classes of `rule-engine-jit`, which requires it. `engine.internal.JitProject` finds the
  project in the application by its name and asks its callable sub process `RuleEngineJit/ruleEngineJit()` for its
  engine, `JitDmnEngine.instance()`, which implements `engine.DmnEngine`; it keeps it until the project changes.
- An external engine is called with JAX-RS on the REST client `ruleEngine` (rest-clients.yaml of `rule-engine`):
  `RuntimeUrlFeature` sends each call to `RuleEngine.Url`. What it is, the connector asks once a minute with a tiny
  DMN file at `/jitdmn/validate`. Unreachable is the BPMN error `rule:engine:unreachable`.
- `engine.RuleEngineClient`: `validate(dmn)` and `evaluate(dmn, input)` of a JIT executor, `evaluateModel(name,
  input)` of a decision service. A call that takes longer than `RuleEngine.TimeoutSeconds` fails with a timeout; a
  model the engine cannot read is `INVALID_MODEL`. The calls of a JIT executor on a decision service, and every change
  of the versions, fail with `NOT_EDITABLE`.
- `JitDmnEngine` of `rule-engine-jit` does what the Kogito JIT executor does for `/jitdmn/dmnresult` and
  `/jitdmn/validate`, and keeps the compiled files by their content (64), so a version is compiled once. The jar of the
  executor, `jitexecutor-dmn`, is not used: its `META-INF/beans.xml` holds no XML element, and the CDI scan of the Ivy
  web server fails on it. `engine.DmnResult` is what the connector reads from every engine: every decision with its
  result, status and findings, the JSON both containers answer (`engine.internal.KieJson`).
- With a decision service, the Business Rule Task reads the inputs and results from the `.dmn` file of the project
  and calls the model by the name the file declares; the case remembers `deployed` instead of a version.
- `evaluation.Evaluator` evaluates a stored version: it hands the DMN file of the version to the engine, keeps the
  decision that was asked for and answers `EvaluateResponse`, or `DECISION_NOT_FOUND` and `EVALUATION_FAILED`.
- Tests replace the DMN engine by `MockDmnEngine` of the test project (`RuleEngine.engine(...)`), which answers in
  the JSON of the executor, or by `MockDecisionService` (`RuleEngine.decisionService(...)`). `MockJitRunner` and
  `MockDecisionService` also serve the endpoints of the two containers, for the REST clients.

## Where the versions are

The versions of the models are files of the Ivy application, in its file area, where IvyScript `File` writes too:
`[Data.Directory]/<security system>/apps/<application>/files/application/rule-engine/` of the engine, e.g. under
`/ivy/data` in the Docker image of the engine. `VersionStore` keeps them, one folder per model:

```
rule-engine/discount/versions.json   status, source, author, dates and previous version of each version
rule-engine/discount/1.dmn           the DMN file of version 1, never changed once written
rule-engine/discount/2.dmn
```

- The store enforces the life cycle: draft, approved, active, retired; at most one active version; an effective date;
  a rollback to the version that was active before. A version activated from the Portal is never replaced by a
  project deployment.
- `versions.json` is replaced in one step, so a reader sees the old or the new file. Changes are serialized within
  the engine. A version whose effective date has come is activated by the first read after it.
- The DMN engine checks a DMN file before it is stored. A file with an input or a result that is
  no text, number or truth value is not stored either (`UNSUPPORTED_TYPE`): see `mapping.DmnType` and
  `dmn.UnsupportedTypes`.
- Every evaluation sends the DMN file of the version to the DMN engine; there is nothing to load or keep in step.
- In the Designer, the file area of the Developer application is under the `work` folder of its engine, which the
  Designer clears when it redeploys the application: versions saved in the Portal are lost there. The files of the
  projects are stored again on their next start.

## Spike result: evaluation without code generation (MARP-4893)

Evaluating models that change at runtime works without code generation and without a service of our own.

- The JIT runner of Apache KIE (`jitexecutor` of `incubator-kie-kogito-apps`) compiles the DMN file of each request
  in memory with the DMN engine of Drools, the same engine Kogito uses, and evaluates it. No KieContainer, no
  restart, no data kept between calls. `JitDmnEngine` does the same inside the Ivy Engine.
- Kogito's Quarkus extension is not used: it compiles models at build time, which is the opposite of what we need.
- Versions: Apache KIE 10.2.0. It reads DMN 1.1 to 1.6. The generator writes DMN 1.5, which the KIE editor upgrades
  to 1.6 on save.
- Inputs are checked against the allowed values of their type: `"Platinum"` for a type that allows `"Gold"` and
  `"Silver"` fails the evaluation. A value of the wrong base type, e.g. a text for a number, is not refused: the
  expressions that use it give null.

## Performance baseline (MARP-4893)

The JIT runner compiles the model of every request, so the time grows with the size of the model. Measured during
the spike, against the JIT runner in a container on the same host (12 core Windows 11 machine), through its REST API,
with one client. In the Ivy Engine the call has no HTTP round trip; the compilation is the same.

| Model | Size | First call | mean | p50 | p95 |
| --- | --- | --- | --- | --- | --- |
| `invoice-discount.dmn` of the demo, 7 rules | 7.5 KB | 143 ms | 14.5 ms | 13.8 ms | 21.6 ms |
| Decision table with 1,000 rules, 2 inputs, hit policy FIRST | 232 KB | 417 ms | 228 ms | 233 ms | 288 ms |

Validating the demo model takes 22 ms (p50).

## Rule Management in the Portal

The Portal has no dependency on the rule engine. It finds it the way it finds Smart Workflow: by the signature of
a callable sub process in the security context (`SubProcessCallStartEvent.find` with `SearchScope.SECURITY_CONTEXT`).
If it is there, the Admin Settings show the tab **Rule Management**; otherwise nothing changes.

| Side | Where | What |
| --- | --- | --- |
| Rule engine | `rule-engine/process/Portal/RuleManagement.p.json`, `com.axonivy.utils.rule.engine.portal.RuleManagement` | The bridge. One start per call, every start answers `result` and `error`, made of JDK types only (String, Integer, Boolean, List, Map), so the Portal needs no class of the rule engine. |
| Rule engine editor | project `rule-engine-editor`: dialog `com.axonivy.utils.rule.engine.editor.RuleEditor`, `RuleEditorController`, process `RuleEditor/editRule.ivp` | The DMN editor for one rule: check it, save it as a draft or live. Any process calls the dialog, `start(String model, Integer version)`; the Portal opens the process start in an iframe and hears from the dialog (`postMessage`) when it closes. Its case and task carry the custom field `HIDE`, so the Portal lists neither. |
| Portal | `com.axonivy.portal.rule.RuleEngineBridge` | Detection (`isAvailable()`) and the calls, through `IvyAdapterService`. |
| Portal | `com.axonivy.portal.bean.RuleManagementBean`, component `com.axonivy.portal.component.RuleManagement`, `rule-management.js` | The tab: the rules, their versions, and the editor dialog of the rule engine in an iframe. Texts under `/ch.ivy.addon.portalkit.ui.jsf/components/RuleManagement` in all five languages. |

The contract, tested by `TestRuleManagement` in `rule-engine-test`:

| Signature | Result |
| --- | --- |
| `ruleManagementModels()` | The stored models and the `.dmn` files of the projects that are not stored yet: name, stored, activeVersion, latestVersion, versionCount, decisions, project, file; pendingVersion and pendingFrom if the application brought a version that is not live (a draft from a project, newer than the active version). The Portal detects the rule engine by this start. |
| `ruleManagementInfo()` | editorLink (the process start of the editor dialog, to which `model` and `version` are added; null if `rule-engine-editor` is not deployed) |
| `ruleManagementVersions(String)` | The versions of a model, newest first: version, status, source, author, description, createdAt, effectiveDate (live from), activatedBy, previousVersion |
| `ruleManagementActivate(String,Integer,String)` | model, version, author |
| `ruleManagementRollback(String,String)` | model, author |
| `ruleManagementRetire(String,Integer)` | model, version: withdraws a version that is not active, e.g. a version of the application the rule owner does not want |

`error` is null on success, else a map with `code` (TIMEOUT, an error code such as INVALID_MODEL, UNSUPPORTED_TYPE
or INVALID_STATE, or FAILED), `message` and `details`.

The Portal side is not in this repository: it was built on the Axon Ivy Portal 14.0.1.2 in the proof of concept,
[rule-engine-poc](https://github.com/mnhnam-axonivy/rule-engine-poc).

## Decisions taken in this implementation

- **One Ivy connector, the DMN engines of Apache KIE.** `rule-engine` holds what runs on the engine: the versions,
  the clients and the mapping; the editor dialog is in `rule-engine-editor`, the JIT executor with the jars of Apache
  KIE in `rule-engine-jit`, so an application with an external engine does not carry them.
- **The engine is found, not configured**: `rule-engine-jit` in the application means the engine inside the Ivy
  Engine, else the engine at `RuleEngine.Url` tells what it is. Only a JIT executor gets the file of each version, so
  only a JIT executor lets the rules change at runtime; the `.dmn` files of the projects are always stored as versions
  then (there is no `AutoDeploy` any more).
- **Every evaluation carries the DMN file.** The DMN engine keeps nothing, so a restart or several engines change
  nothing. The price is the compilation of the model with each evaluation, see
  [Performance baseline](#performance-baseline-marp-4893).
- **Versions are files of the Ivy application**, in its file area, not in the system database as MARP-4895
  describes. An Ivy cluster needs the data directory on shared storage, as for any application files; two nodes that
  change the same model at the same moment are not coordinated.
- **Dropdown**: the inscription API of 14.0.1 has no single-select and no button. The decision dropdown is the
  multi-select widget, the first selected entry is used.
- **New DMN Rule**: a `.dmn` file is created in the menu of a project, Axon Ivy > New > New DMN Rule of the VS Code
  extension in `rule-engine-vscode/`. The Business Rule Task only selects decisions of existing files.
- **The mask shows every decision**: the inscription API builds the mask without the configuration of the element,
  so its groups Input and Output hold the mapping fields of every decision of the project. The proof of concept
  showed those of the first selected decision only, with an inscription view of its own; that view is not part of
  this repository.
- **Explicit mapping**: each input of the decision reads the process data chosen for it, a field or a calculation;
  each result fills the field chosen for it. An input without process data stops the element, a result without a
  field is not written. An element that maps nothing of its decision, e.g. one saved before the mask had a mapping,
  finds the fields by name as before, and the Runtime Log says so.
- **Types**: texts, numbers, truth values, dates and times, structures and lists, as New DMN Rule writes them
  (`mapping.DmnType`, `mapping.MappedType`). The parser reads the type of every input and result into a tree of its
  item definitions. An input follows that tree: a data class gives the components of its structure and nothing else,
  dates and times go as ISO texts local to the time zone of the engine, as the DMN engine of the Kogito JIT executor
  takes them in JSON. A result follows the type of its field: a structure fills a new object of its data class, a list
  a List of Ivy. Durations, enums, no type and `Any` are refused.
- **Model names**: the name of a model is the file name of the `.dmn` file.
- **Packed projects**: an engine keeps a deployed project as its `.iar`; `Project.directory()` is then that file.
  `ProjectDmnFiles` reads the `.dmn` files from it as a zip (under `META-INF/ivy`), so the Business Rule Task and
  the Portal find them on an engine as in the Designer. Writing a file (`RuleEngine.export`) needs the project
  folder of the Designer.
- **Rules change in the Portal, fields in the project**: a rule owner changes the rules of a model, its conditions
  and their results. A version that also changes its fields, the decisions with the inputs they need and the results
  they give, is stored as a draft and cannot go live from the Portal: the processes map the fields of the `.dmn` file
  of the project. A developer changes that file the same way, maps the fields in the Business Rule Tasks and deploys;
  then the version can be activated. Its row in the Portal says which fields it changes.
- **The editor is a project of its own**: `rule-engine-editor` carries the KIE editor (11 MB), so a project that
  only evaluates rules does not. The dialog checks and saves on the engine through the connector. Any process can use it, and the Portal shows it in an iframe
  instead of embedding the KIE editor itself. For now anybody may open its process start; a permission comes
  later.

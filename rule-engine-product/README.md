# Axon Ivy Rules Engine

Use business rules in your processes without writing code. Rules are modelled as
[DMN](https://www.omg.org/dmn/) decision tables, live as `.dmn` files in your Ivy project and are evaluated by a DMN
engine of Apache KIE: inside the Axon Ivy Engine, or an external one at a URL.

The Axon Ivy Rules Engine is based on Kogito and Drools from the open source project Apache KIE.

- **Business Rule Task**: a process element that evaluates a decision with your process data. Its mask maps each
  input and each result of the decision to process data.
- **Rules change without deployment**: with a JIT executor, a new version of a model is live with the next
  evaluation. Versions can be activated at an effective date and rolled back. They are files of your Ivy application.
- **Start from your process data**: New DMN Rule in the menu of a project generates a ready-to-edit `.dmn` file from
  fields of your data classes, and you only fill in the rules.
- **Small or official**: the JIT executor in the project `rule-engine-jit` runs inside the Axon Ivy Engine, with
  nothing beside it. For more, an external DMN engine in Docker: the JIT executor of Apache KIE, or a decision service
  built from your `.dmn` files.
- **Edit rules in the browser**: the DMN editor of Apache KIE in a dialog, project `rule-engine-editor`, for the
  Portal and any process.

## Demo

Start `InvoicePricingDemo/start.ivp`: an invoice with six lines. Its discount and its special discount are decided by
`dmn/invoice-discount.dmn`, a model as New DMN Rule creates it: input the data class `Invoice`, output the data class
`InvoiceDiscount`. Change the invoice, click **Apply rules**, and see which rule decided.

| Part | What it shows |
| --- | --- |
| Dialog `InvoicePricingDialog` | The customer, the customer tier and six lines with their categories. **Apply rules** shows the order amount, both discounts with their reasons and the total, and the table of the version that decided, with the rule that matched marked. |
| Callable `InvoicePricing`, `price(Invoice)` | A Script sums the lines into `orderAmount`. The Business Rule Task gives `in.invoice`, its lines included, to the one input `invoice`, and maps the columns of the result to `discountPercent`, `discountReason`, `specialDiscountPercent` and `specialDiscountReason` of `in.invoice`. A Script applies both discounts. An error comes back in `errorCode` and `errorMessage`. |
| `dmn/invoice-discount.dmn` | The decision table `invoice_discount`, hit policy FIRST, as New DMN Rule wrote it and then narrowed to the columns the rules read: `invoice.customerTier`, `invoice.orderAmount`, and two that compute their values from the lines in FEEL, `count(invoice.lines[category = "Accessories"])` and `count(distinct values(invoice.lines.category))`. Its 16 rules give the discount by tier and order amount, and the special discount: 1 % for Gold customers with 3 or more accessory lines, 0.5 % for 4 categories. |

Try this on the page:

1. Tier **Gold** instead of Silver: 5 % instead of 2 %, and 1 % special discount for the 3 accessory lines.
2. Change a line to another category: fewer accessory lines or categories, another special discount.
3. **5** laptops instead of 4: the order is 10,400, and the rule for orders of 10,000 or more decides.
4. In the Portal (Rule Management), change the discount of "Silver customer" from 2 to 3 %, save and
   activate, then **Apply rules** again: the page shows the new version and its table, without a deployment. Roll back
   and it is as before.

Change a rule in the browser with the DMN editor dialog of `rule-engine-editor` (see
[Edit rules in the browser](#edit-rules-in-the-browser)). Edit the `.dmn` files of a project in VS Code with the
[Apache KIE DMN editor for VS Code](https://marketplace.visualstudio.com/items?itemName=kie-group.vscode-extension-kogito-bundle).

## Setup

### 1. The DMN engine

The connector finds its DMN engine: the project `rule-engine-jit` in your application, else the engine at the
variable `RuleEngine.Url`.

| DMN engine | How | Rules at runtime |
| --- | --- | --- |
| The JIT executor inside the Axon Ivy Engine | Deploy the project `rule-engine-jit` with your application: the Market installs it as a dependency beside `rule-engine`. It brings the jars of Apache KIE (27 MB). Nothing to install or start. | Edited in the Portal and the editor dialog, stored as versions, activated |
| The JIT executor of Apache KIE in a container | Remove the dependency `rule-engine-jit`, run the image `apache/incubator-kie-kogito-jit-runner:10.2.0` and set `RuleEngine.Url` to it. | Edited, stored as versions, activated |
| A decision service of Apache KIE, the official DMN engine | Remove the dependency `rule-engine-jit`, build an image of the decision service from the `.dmn` files of your project and set `RuleEngine.Url` to it. | Not changed at runtime: change the `.dmn` files and build the image again |

The connector asks an external engine what it is: a JIT executor answers `/jitdmn/validate`, a decision service does
not. The Runtime Log says which engine evaluates the rules. The repository of the connector has both containers in
`docker-examples`, with a `compose.yaml` each.

A JIT executor keeps no data: the versions of the models are files of your Ivy application, which hands the file of
the active version to the engine with every evaluation. The JIT executor inside the Axon Ivy Engine compiles a
version once and keeps it. A decision service holds the models it was built from: the Business Rule Task reads the
inputs and results of a decision from the `.dmn` file of your project and calls the model by the name the file
declares, so build the image from the same files. In Rule Management of the Portal and in the editor dialog, its
rules are read-only.

External engines have no authentication of their own: run them where only the Axon Ivy Engine reaches them, or
configure TLS and authentication in the REST client `ruleEngine`.

### 2. Configure the connector

The variables of the connector, in the variables of your application:

```yaml
@variables.yaml@
```

### 3. Use the Business Rule Task

1. Put your `.dmn` file in the folder `dmn` of your project, or create one, see
   [Create a DMN rule from your data classes](#4-create-a-dmn-rule-from-your-data-classes).
2. Add the element **BusinessRuleTask** from *Extensions › Program Elements* to your process.
3. Select the decision in the dropdown **DMN decision**. It lists every `.dmn` file of the project and its decisions.
4. Map its inputs and results: each one is a row with its name, its type below it and a script field.

| Group | Row | Meaning |
| --- | --- | --- |
| Decision | DMN decision | The decision to evaluate: `model › decision`, or `model › all decisions`. Each entry lists the inputs and results of its decision, with their types. |
| Input | One per input the decision needs | The process data the input reads: a field like `in.invoice.orderAmount`, or a calculation like `in.total * 2`. Every input needs one. |
| Output | One per result | The field the result fills, like `in.invoice.discountPercent`: a field, not a calculation. A result without a field is not written. With several output columns, each column is a row. |

The mask shows the rows of every decision of the project: the inscription API builds the mask without the
configuration of the element. Map the rows of the decision you selected.

An element that maps nothing of its decision, for example one saved before its mask had a mapping, finds the fields
by name as before: an input `customerTier` reads the field `customerTier` of the process data, also of a nested data
class, and a result fills the field with its name. The Runtime Log says so; map the element to end it.

**Types.** This version maps these types, in both directions:

| DMN | Process data |
| --- | --- |
| string | String |
| number | Number, Integer, Long, Short, Byte, Double, Float, BigDecimal, BigInteger and their primitives |
| boolean | Boolean |
| date | Date, java.time.LocalDate |
| time | Time, java.time.LocalTime |
| date and time | DateTime, java.util.Date, java.time.LocalDateTime |
| a structure, an item definition with components | a data class: each component is the field of the same name |
| a list, an item definition that is a collection | List, java.util.List of one of these types |

- **Dates and times** go to the DMN engine as ISO texts, e.g. `2026-01-15`, `10:30:00` and `2026-01-15T10:30:00`. A
  date and time is in the time zone of the Axon Ivy Engine; a result with an offset or a zone is moved to that time
  zone. A value gives the parts it has: a DateTime gives its day to a date, a Date is a date and time at midnight.
- **A data class** gives the components its structure declares, nothing else: its other fields stay in the process.
  A result that is a structure fills a new object of the data class of its field. A component that the data class
  lacks is an error.
- **A list** gives each element as its type says; a result that is a list fills a List of the type of the field.

A field that is not set is sent as `null`. Every other type is refused, where it shows up: a duration, an enum, and
an input or a result without a type or with the type `Any`, also as a component of a structure or as the element of
a list.

| Where | What is checked |
| --- | --- |
| New DMN Rule | The same types: a field of another type, e.g. a Duration or an enum, is left out of the table. |
| The mask of the Business Rule Task | An input or a result of another type says *not supported* in its tooltip, and so does its decision in the dropdown. A text, a number and a truth value require process data of their type. |
| A run of the Business Rule Task | A model with an input or a result of another type is not stored (`rule:engine:dmn`, code `UNSUPPORTED_TYPE`). Process data of another type than its input, e.g. a text where the model declares a number, also in a component of a data class, a component that the data class lacks, and a field of another type raise `rule:engine:mapping`, with the place of the value. |
| The Portal and the editor | **Check** reports the types that are not supported; such a model is not saved and not activated. |

A table that gives every matching rule (hit policy COLLECT without an aggregation, RULE ORDER or OUTPUT ORDER)
gives a list: of its rows, which fill a list of data classes, or of the values of its one column. The type mapping is
in `com.axonivy.utils.rule.engine.mapping`: `DmnType` for the values, `ValueConverter` for structures and lists.

**Traceability.** The Business Rule Task always evaluates the active version of the model. The version that
decided is stored on the case as custom field `ruleVersion_<model>`; read it in a script with
`ivy.case.customFields().stringField("ruleVersion_invoice-discount").getOrNull()`.

**Errors.** Catch them with an Error Boundary Event or an Error Start Event. The error code `rule:engine`
catches all of them.

| BPMN error | Raised when |
| --- | --- |
| `rule:engine:timeout` | The DMN engine did not answer within `RuleEngine.TimeoutSeconds`. |
| `rule:engine:unreachable` | No DMN engine: the external engine at `RuleEngine.Url` does not answer, or the application has neither `rule-engine-jit` nor `RuleEngine.Url`. |
| `rule:engine:dmn` | Unknown model, no active version, unknown decision, invalid DMN file, a DMN file with a type that is not supported, failed evaluation. The error attribute `ruleEngineCode` holds the code, e.g. `NO_ACTIVE_VERSION`. |
| `rule:engine:mapping` | No decision selected, an input has no process data, a result does not fit its field, or process data or a field has a type that is not supported. |

### 4. Create a DMN rule from your data classes

With the VS Code extension in `rule-engine-vscode` of this repository, beside the Axon Ivy Designer extension:

1. Right-click a file of the project and choose **Axon Ivy › New › New DMN Rule**, or run **Axon Ivy: New DMN Rule**
   in the command palette, then enter its name, e.g. `member-discount`. It writes `dmn/<name>.dmn` with a default
   table. The name must not be taken by another rule of the project. A model is named after its file: use a name
   that no `.dmn` file of the projects it requires has either, the extension does not check them yet.
2. A page opens. Choose a data class of the project or of the projects it requires as input, and one as output.
   **Create decision table** writes the table from their fields; **Skip** keeps the default table, a text in and a
   text out, to rename.
3. Write your rules above the placeholder rule, in the DMN editor.
4. Select the decision in a Business Rule Task and map its inputs and results: the input, e.g. `invoice`, to process
   data of the input data class, e.g. `in.invoice`, and each column of the result to a field, e.g.
   `in.invoice.discountPercent`.

The input data class is one input of the model, e.g. `invoice`, with a column per value down through the data
classes it contains: `invoice.customer.tier`. The output data class types the result of the decision, with a column
per field. The fields of the types in *Types* above are mapped; a field of another type, e.g. a Duration or an enum,
is left out.

## Edit rules in the browser

The project `rule-engine-editor` has a dialog for one rule, `com.axonivy.utils.rule.engine.editor.RuleEditor`, with
the DMN editor of Apache KIE, the one of the KIE extension for VS Code. It is a project of its own beside the
connector, which it requires, because the KIE editor is big (11 MB): the Market installs it with the demo; deploy it
with your application wherever rules are changed in the browser, also for the Portal.

It opens the active version of a model, or a version you name,
or the `.dmn` file of its project if the model is not stored yet. Select the decision in the diagram and click
**Edit** to change its table. **Check** lets the DMN engine look at it; **Save as draft** and **Save and activate**
store a new version, which the DMN engine checks first.

| Open it from | How |
| --- | --- |
| A process of a project that requires `rule-engine-editor` | A Dialog Call of `RuleEditor`, `start(String model, Integer version)`; version null opens the active one |
| A link, or a project without the dependency | The process start `RuleEditor/editRule.ivp` of `rule-engine-editor`, with the parameters `model` and `version` (optional) |
| The Axon Ivy Portal | **Edit** in Rule Management, see below: it shows the dialog in an iframe |

For now anybody may open the process start; a permission comes later. The cases it creates carry the custom field
`HIDE`, so the Portal lists neither them nor their tasks.

## Rule Management in the Axon Ivy Portal

If the Axon Ivy Portal runs in the same security context as the rule engine, its **Admin Settings** have a tab
**Rule Management** for Portal administrators (role `AXONIVY_PORTAL_ADMIN`). Without the rule engine the tab is
not there and the Portal works as before.

- The table lists the stored models with their active version, and the `.dmn` files of the projects that are not
  stored yet.
- **Edit** opens the active version in the editor dialog of `rule-engine-editor`, inside the tab; without that
  project in the application, the tab says so. **Check** lets the DMN
  engine check the model, **Save as draft** and **Save and activate** store a new version with the source
  *portal* and the user as author. A project deployment never replaces it. **Close** brings the list back.
- **Show versions** lists all versions: open any of them in the editor, activate it, or roll back.

A rule owner changes the rules of a model in the Portal: its conditions and their results. A version that also
changes its fields, the decisions with the inputs they need and the results they give, is saved as a draft and cannot
be activated: the processes map the fields of the `.dmn` file of the project. **Show versions** says on its row which
fields it changes. A component of a structure that changes its type, or is added or removed, changes its field too.
A developer changes the file the same way, maps the fields in the Business Rule Tasks and deploys; then the version
can be activated.

The inputs and results of a model have the types of *Types* above. **Check** reports an input or a result of another
type, for example a duration, and such a model is neither saved nor activated.

## Rule versions

Every change of a model is a new version. At most one version of a model is active.

The versions are files of the application, in its file area under the data directory of the engine: a folder
`rule-engine/<model>` with the `.dmn` file of every version and `versions.json`, which describes them. Back them up
with the data of the engine. In a cluster, the data directory has to be on shared storage.

| Status | Meaning |
| --- | --- |
| draft | Stored, not released. Can be evaluated explicitly for a test run. |
| approved | Released. With an effective date it becomes active at that time. |
| active | Answers the evaluations of the model. |
| retired | Was replaced or withdrawn. Stays available for a rollback. |

**Source of truth.** The Ivy project provides the initial version, the application holds the live versions.

- When a project starts and whenever a `.dmn` file has changed, the DMN engine checks the file and it is stored as a
  version with the source *project*. Content that is already stored does not create another version.
- A version from the project becomes active if no version is active yet, or if the active version also
  came from a project. So during development a saved file is live with the next evaluation.
- A version that was activated from the Portal or through the API is never replaced by a deployment.
  The version of the project is stored as draft and can be activated on purpose.
- To bring the live rules back into the project, export the version (`RuleEngine.export`).

With a decision service, nothing is stored: the service holds the models it was built from.

**Java API for a Rules UI.**

```java
ModelVersion draft = RuleEngine.register("invoice-discount", dmnXml, "rule.editor", "Silver customers get 3%");
RuleEngine.approve("invoice-discount", draft.version());
RuleEngine.activate("invoice-discount", draft.version(), "rule.approver");            // live at once
RuleEngine.activate("invoice-discount", draft.version(), "rule.approver", effective);  // live at a date
RuleEngine.rollback("invoice-discount", "rule.approver");                              // back to the previous version
List<ModelVersion> versions = RuleEngine.versions("invoice-discount");
```

## Migrate decision tables from XLS

1. Convert the XLS decision table into a `.dmn` file: one column per condition and action,
   one rule per row. An AI assistant does this well; review the result in the DMN editor.
2. Run the same test cases against the old XLS rules and the new model and compare the results.
   A draft can be evaluated before it is active: `RuleEngine.evaluate(model, version, decision, input)`.
3. Only identical results count as migrated.

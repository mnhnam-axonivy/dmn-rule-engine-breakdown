# DMN engines in Docker

Two external DMN engines for the rule engine connector, both of Apache KIE 10.2.0, the release of the connector. The
connector uses the engine at the variable `RuleEngine.Url` when the application has no project `rule-engine-jit`; it
asks the engine what it is.

| Folder | Engine | URL | Rules at runtime |
| --- | --- | --- | --- |
| [jit-executor](jit-executor) | The JIT executor of Apache KIE as published, `apache/incubator-kie-kogito-jit-runner:10.2.0`. It compiles the DMN file each call carries and keeps nothing. | `http://localhost:8090` | Edited and activated in the Portal or the editor dialog: the connector keeps the versions and sends the active one with each call. |
| [dmn-engine](dmn-engine) | A decision service of Apache KIE on Quarkus, built from the `.dmn` files of an Ivy project: each model has its endpoint `POST /<model>/dmnresult`. | `http://localhost:8091` | Not changed at runtime: change the `.dmn` files of the project and build the image again. |

## Run them

```bash
cd docker-examples/jit-executor && docker compose up -d
cd docker-examples/dmn-engine && docker compose up -d --build
```

Then set `RuleEngine.Url` of the application to one of them, in the variables of the application, and deploy it
without the project `rule-engine-jit`. The Runtime Log says which engine evaluates the rules, e.g. *Rule engine: the
rules are evaluated by the DMN engine at http://localhost:8091, they cannot be changed at runtime.*

`smoke-test.sh` checks both with the model `invoice-discount` of the demo, and `RuleEngineContainerTest` of
`rule-engine-test` checks the connector against them:

```bash
docker-examples/smoke-test.sh
RULE_ENGINE_CONTAINERS=true mvn verify
```

## The models of the DMN engine

The image holds the `.dmn` files of the build context `models`, which `compose.yaml` takes from the demo of this
repository. For your project, point it at its `dmn` folder:

```yaml
    build:
      context: .
      additional_contexts:
        models: ../../my-project/dmn
```

or build without compose:

```bash
docker build --build-context models=../../my-project/dmn -t my-dmn-engine docker-examples/dmn-engine
```

A model is named by the attribute `name` of its definitions; New DMN Rule writes the name of the file there. The
connector calls the model of a Business Rule Task by that name, and reads its inputs and results from the `.dmn` file
of the project: build the image from the same files as the project, or the two disagree.

## Security

Neither engine has authentication: both compose files publish the port on `127.0.0.1` only. Run them where only the
Axon Ivy Engine reaches them, or put them behind a proxy and configure TLS and authentication in the REST client
`ruleEngine` of the connector (`rest-clients.yaml` of `rule-engine`).

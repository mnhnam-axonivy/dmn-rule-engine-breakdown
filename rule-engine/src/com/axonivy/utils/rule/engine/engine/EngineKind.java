package com.axonivy.utils.rule.engine.engine;

/** Only a JIT executor lets rules change at runtime: each call carries the DMN file of the active version. */
public enum EngineKind {

  /** The project rule-engine-jit of the application. */
  INTERNAL_JIT("the internal JIT executor", true),
  /** A JIT runner at RuleEngine.Url. */
  EXTERNAL_JIT("the JIT executor at %s", true),
  /** A decision service at RuleEngine.Url, built from the .dmn files. */
  EXTERNAL_RUNTIME("the DMN engine at %s", false);

  private final String description;
  private final boolean editable;

  EngineKind(String description, boolean editable) {
    this.description = description;
    this.editable = editable;
  }

  public boolean editable() {
    return editable;
  }

  public boolean external() {
    return this != INTERNAL_JIT;
  }

  public String describe(String url) {
    return description.formatted(url);
  }
}

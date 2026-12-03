package com.axonivy.utils.rule.engine.jit;

import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.kie.dmn.api.core.DMNMessage;
import org.kie.dmn.api.core.DMNModel;
import org.kie.dmn.api.core.DMNRuntime;
import org.kie.dmn.core.compiler.profiles.ExtendedDMNProfile;
import org.kie.dmn.core.internal.utils.DMNRuntimeBuilder;
import org.kie.dmn.core.internal.utils.DynamicDMNContextBuilder;
import org.kie.dmn.validation.DMNValidator;
import org.kie.dmn.validation.DMNValidator.Validation;
import org.kie.dmn.validation.DMNValidatorFactory;
import org.kie.internal.io.ResourceFactory;

import com.axonivy.utils.rule.engine.dmn.internal.DmnHash;
import com.axonivy.utils.rule.engine.engine.DmnEngine;
import com.axonivy.utils.rule.engine.engine.DmnResult;
import com.axonivy.utils.rule.engine.engine.entity.Message;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineApiException;

/**
 * The KIE JIT executor in this JVM, handed to rule-engine by the callable sub process ruleEngineJit(). Unlike the JIT
 * runner, it keeps the compiled files, by content.
 */
public final class JitDmnEngine implements DmnEngine {

  private interface Errors {
    String UNREADABLE_MODEL = "The DMN engine cannot read the model: %s";
  }

  private static final int COMPILED_FILES = 64;

  private static final JitDmnEngine INSTANCE = new JitDmnEngine();

  private record Compiled(DMNRuntime runtime, DMNModel model) {}

  /** Lazy, so that it is created inside {@link #inEngine(Supplier)}. */
  private static final class Validator {
    static final DMNValidator INSTANCE = DMNValidatorFactory.newValidator(List.of(new ExtendedDMNProfile()));
  }

  /** LRU by content hash. */
  private final Map<String, Compiled> compiled = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
    private static final long serialVersionUID = 1L;

    @Override
    protected boolean removeEldestEntry(Map.Entry<String, Compiled> eldest) {
      return size() > COMPILED_FILES;
    }
  });

  private JitDmnEngine() {}

  public static JitDmnEngine instance() {
    return INSTANCE;
  }

  @Override
  public List<Message> validate(String dmn) {
    return inEngine(() -> DmnMessages.of(Validator.INSTANCE.validate(new StringReader(dmn == null ? "" : dmn),
        Validation.VALIDATE_SCHEMA, Validation.VALIDATE_MODEL, Validation.VALIDATE_COMPILATION,
        Validation.ANALYZE_DECISION_TABLE)));
  }

  @Override
  public DmnResult evaluate(String dmn, Map<String, Object> input) {
    return inEngine(() -> {
      Compiled model = compiled(dmn);
      var context = new DynamicDMNContextBuilder(model.runtime().newContext(), model.model())
          .populateContextWith(input);
      return DmnResults.of(model.runtime().evaluateAll(model.model(), context));
    });
  }

  private Compiled compiled(String dmn) {
    String fingerprint = DmnHash.of(dmn == null ? "" : dmn);
    Compiled known = compiled.get(fingerprint);
    if (known != null) {
      return known;
    }
    Compiled fresh = compile(dmn);
    compiled.put(fingerprint, fresh);
    return fresh;
  }

  private static Compiled compile(String dmn) {
    try {
      var resource = ResourceFactory.newReaderResource(new StringReader(dmn == null ? "" : dmn),
          StandardCharsets.UTF_8.name());
      DMNRuntime runtime = DMNRuntimeBuilder.fromDefaults().buildConfiguration().fromResources(List.of(resource))
          .getOrElseThrow(ex -> new IllegalStateException(ex.getMessage(), ex));
      DMNModel model = runtime.getModels().get(0);
      if (model.hasErrors()) {
        throw new IllegalStateException(model.getMessages(DMNMessage.Severity.ERROR).stream()
            .map(DMNMessage::getText).collect(Collectors.joining(", ")));
      }
      return new Compiled(runtime, model);
    } catch (RuntimeException ex) {
      throw RuleEngineApiException.badRequest(RuleEngineApiException.INVALID_MODEL,
          Errors.UNREADABLE_MODEL.formatted(DmnMessages.readable(ex.getMessage())), null, ex);
    }
  }

  /** KIE finds its services through the context class loader, which must hold its jars. */
  private static <T> T inEngine(Supplier<T> call) {
    var thread = Thread.currentThread();
    var previous = thread.getContextClassLoader();
    thread.setContextClassLoader(JitDmnEngine.class.getClassLoader());
    try {
      return call.get();
    } finally {
      thread.setContextClassLoader(previous);
    }
  }
}

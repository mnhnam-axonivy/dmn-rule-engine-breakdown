package com.axonivy.utils.rule.engine.dmn;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.axonivy.utils.rule.engine.engine.entity.Message;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineApiException;
import com.axonivy.utils.rule.engine.mapping.DmnType;
import com.axonivy.utils.rule.engine.mapping.MappedType;

/**
 * The inputs and results of a model whose types this version does not map, see {@link DmnType} and
 * {@link MappedType}: a duration, a function and so on, also no type at all and Any, also as a component of a
 * structure or as the element of a list. Such a model is not stored, and no Business Rule Task evaluates it.
 */
public final class UnsupportedTypes {

  private interface Findings {
    String INPUT = "the input '%s' %s";
    String OUTPUT = "the output '%s' of the decision '%s' %s";
  }

  private interface Summaries {
    String SUMMARY = "%s uses types that are not supported: %s. Supported are " + DmnType.DMN_NAMES + ".";
    String THE_MODEL = "The model '%s'";
  }

  /** The type of an input that the model does not declare. */
  private static final MappedType NO_TYPE = new MappedType.Other(null);

  private UnsupportedTypes() {}

  /** @return every input and result of the model with a type that is not supported, in words; empty if there is none */
  public static List<String> of(DmnModelInfo info) {
    return of(info, info.inputNames(), info.decisions());
  }

  /**
   * @param inputs the names of the inputs to check, e.g. the ones a decision needs
   * @param decisions the decisions whose results are checked
   */
  public static List<String> of(DmnModelInfo info, Collection<String> inputs, Collection<DmnModelInfo.Decision> decisions) {
    var findings = new ArrayList<String>();
    Map<String, MappedType> inputTypes = info.inputMappedTypes();
    for (String input : inputs) {
      inputTypes.getOrDefault(input, NO_TYPE).unsupported()
          .ifPresent(why -> findings.add(Findings.INPUT.formatted(input, why)));
    }
    for (var decision : decisions) {
      for (var output : decision.outputs()) {
        output.mappedType().unsupported()
            .ifPresent(why -> findings.add(Findings.OUTPUT.formatted(output.name(), decision.name(), why)));
      }
    }
    return findings;
  }

  /**
   * @param info what the model declares; null if it cannot be read, which the DMN engine reports
   * @throws RuleEngineApiException UNSUPPORTED_TYPE with the findings, if the model has any
   */
  public static void refuse(String model, DmnModelInfo info) {
    List<String> findings = info == null ? List.of() : of(info);
    if (!findings.isEmpty()) {
      throw RuleEngineApiException.badRequest(RuleEngineApiException.UNSUPPORTED_TYPE,
          summary(Summaries.THE_MODEL.formatted(model), findings), findings.stream().map(Message::error).toList(), null);
    }
  }

  /**
   * @param what what has the types, e.g. <code>The model 'discount'</code>
   * @param findings the findings of {@link #of}
   * @return one sentence with all findings and the supported types
   */
  public static String summary(String what, List<String> findings) {
    return Summaries.SUMMARY.formatted(what, String.join("; ", findings));
  }
}

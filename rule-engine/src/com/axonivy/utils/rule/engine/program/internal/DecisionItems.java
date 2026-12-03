package com.axonivy.utils.rule.engine.program.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import com.axonivy.utils.rule.engine.dmn.DmnModelInfo;
import com.axonivy.utils.rule.engine.dmn.UnsupportedTypes;

import ch.ivyteam.ivy.process.program.ui.select.SelectItem;

/** The entries of the decision dropdown: each decision of a model, and all decisions of a model with several. */
final class DecisionItems {

  private interface Icons {
    String DECISION = "📋";
    String ALL_DECISIONS = "🗂️";
    String WARNING = "⚠️";
  }

  private DecisionItems() {}

  static List<SelectItem> of(List<ProjectModel> models) {
    var items = new ArrayList<SelectItem>();
    for (var model : models) {
      DmnModelInfo info = model.info();
      if (info == null) {
        items.add(unreadableItem(model));
        continue;
      }
      info.decisions().forEach(decision -> items.add(decisionItem(model, info, decision)));
      if (info.decisions().size() > 1) {
        items.add(allDecisionsItem(model, info));
      }
    }
    return items;
  }

  private static SelectItem unreadableItem(ProjectModel model) {
    return SelectItem.of(model.name(), model.name() + " (cannot be read)", Icons.WARNING,
        model.location() + EditorTexts.PART_SEPARATOR + model.parseError());
  }

  private static SelectItem decisionItem(ProjectModel model, DmnModelInfo info, DmnModelInfo.Decision decision) {
    boolean supported = UnsupportedTypes.of(info, decision.requiredInputs(), List.of(decision)).isEmpty();
    String description = model.location() + remark(supported) + EditorTexts.PART_SEPARATOR + "in: "
        + info.describeInputs(decision) + EditorTexts.PART_SEPARATOR + "out: " + DmnModelInfo.describeOutputs(decision);
    return SelectItem.of(model.name() + Conf.SEPARATOR + decision.name(), model.name() + " › " + decision.name(),
        supported ? Icons.DECISION : Icons.WARNING, description);
  }

  private static SelectItem allDecisionsItem(ProjectModel model, DmnModelInfo info) {
    boolean supported = UnsupportedTypes.of(info).isEmpty();
    String outputs = info.decisions().stream().map(DmnModelInfo::describeOutputs).collect(Collectors.joining(", "));
    String description = model.location() + remark(supported) + EditorTexts.PART_SEPARATOR
        + "evaluates every decision of the model" + EditorTexts.PART_SEPARATOR + "in: "
        + DmnModelInfo.describe(info.inputNames(), info.inputTypes()) + EditorTexts.PART_SEPARATOR + "out: " + outputs;
    return SelectItem.of(model.name(), model.name() + " › all decisions",
        supported ? Icons.ALL_DECISIONS : Icons.WARNING, description);
  }

  /** @return what the dropdown says about a choice with a type that is not supported; nothing about any other */
  private static String remark(boolean supported) {
    return supported ? "" : EditorTexts.PART_SEPARATOR + "has types that are " + EditorTexts.NOT_SUPPORTED;
  }
}

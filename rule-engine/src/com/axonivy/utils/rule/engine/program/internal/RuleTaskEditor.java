package com.axonivy.utils.rule.engine.program.internal;

import java.util.List;

import ch.ivyteam.ivy.application.project.Project;
import ch.ivyteam.ivy.process.program.ui.ProgramGroupBuilder;
import ch.ivyteam.ivy.process.program.ui.ProgramUiBuilder;
import ch.ivyteam.ivy.process.program.ui.ProgramWidget;

/**
 * The inscription mask of the Business Rule Task: the decision, the process data its inputs read and the fields its
 * results fill.
 * <p>The inscription API builds the mask without the configuration of the element, so the groups Input and Output
 * hold the fields of every choice of the dropdown. Their keys name the choice they belong to (see {@link Conf}): the
 * inscription view of the Designer shows the fields of the first selected decision only, as a mapping table.</p>
 * <p>The types are texts, numbers, truth values, dates and times, structures and lists, see
 * {@link com.axonivy.utils.rule.engine.mapping.DmnType}. The field of a text, a number or a truth value requires
 * process data of its type. An input or a result of another type, e.g. a duration, says so in its tooltip, and its
 * decision in the dropdown: the Business Rule Task does not evaluate it.</p>
 */
public class RuleTaskEditor {

  public static final String DECISION_GROUP = "📋 Decision";
  public static final String INPUT_GROUP = "📥 Input";
  public static final String OUTPUT_GROUP = "📤 Output";
  public static final String DECISION_HELP = String.join("\n",
      "A decision of a .dmn file of this project.",
      "New file: Axon Ivy > New > DMN Rule in the menu of the project.");
  public static final String INPUT_HELP = String.join("\n",
      "The process data each input reads, e.g. in.order.amount.",
      "Every input needs one.");
  public static final String OUTPUT_HELP = String.join("\n",
      "The field each result fills, e.g. in.order.discount: a field, not a calculation.",
      "Empty: the result is not written.");
  public static final String NOT_SUPPORTED = EditorTexts.NOT_SUPPORTED;
  private static final String DECISION_LABEL = "DMN decision:";

  public void editor(ProgramUiBuilder ui) {
    List<ProjectModel> models = ProjectModel.of(currentProject());
    ui.group(DECISION_GROUP)
        .add(ui.multiSelect(Conf.DECISION)
            .label(DECISION_LABEL)
            .items(DecisionItems.of(models))
            .create())
        .add(ui.label(DECISION_HELP).multiline().create())
        .create();
    List<MappingFields.Choice> choices = MappingFields.of(models);
    if (!choices.isEmpty()) {
      group(ui, INPUT_GROUP, INPUT_HELP, choices.stream().flatMap(choice -> choice.inputs().stream()).toList());
      group(ui, OUTPUT_GROUP, OUTPUT_HELP, choices.stream().flatMap(choice -> choice.outputs().stream()).toList());
    }
  }

  private static void group(ProgramUiBuilder ui, String name, String help, List<MappingFields.Field> fields) {
    ProgramGroupBuilder group = ui.group(name).add(ui.label(help).multiline().create());
    fields.forEach(field -> group.add(scriptField(ui, field)));
    group.create();
  }

  /** A field named like the input or result; its type is the help, the tooltip of its row in the mapping table. */
  private static ProgramWidget scriptField(ProgramUiBuilder ui, MappingFields.Field field) {
    var scriptField = ui.scriptField(field.key()).label(field.name());
    if (field.help() != null) {
      scriptField.help(field.help());
    }
    if (field.ivyType() != null) {
      scriptField.requireType(field.ivyType());
    }
    return scriptField.create();
  }

  private static Project currentProject() {
    try {
      return Project.current();
    } catch (RuntimeException ex) {
      return null;
    }
  }
}

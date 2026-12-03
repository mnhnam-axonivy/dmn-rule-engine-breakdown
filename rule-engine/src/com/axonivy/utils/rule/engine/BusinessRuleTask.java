package com.axonivy.utils.rule.engine;

import java.net.URI;

import com.axonivy.utils.rule.engine.program.internal.RuleTaskEditor;
import com.axonivy.utils.rule.engine.program.internal.RuleTaskExecutor;
import com.axonivy.utils.rule.engine.version.ModelDeployer;
import com.axonivy.utils.rule.engine.version.VersionStore;

import ch.ivyteam.ivy.application.project.Project;
import ch.ivyteam.ivy.environment.Ivy;
import ch.ivyteam.ivy.process.program.activity.AbortableExecution;
import ch.ivyteam.ivy.process.program.activity.ProgramExecutor;
import ch.ivyteam.ivy.process.program.element.ProgramIconDecorator;
import ch.ivyteam.ivy.process.program.exec.ProgramContext;
import ch.ivyteam.ivy.process.program.ui.ProgramEditorUi;
import ch.ivyteam.ivy.process.program.ui.ProgramUiBuilder;

/** Business Rule Task: evaluates a DMN decision with the process data chosen in its mapping. */
public class BusinessRuleTask implements ProgramExecutor, ProgramEditorUi, ProgramIconDecorator {

  private interface Logs {
    String REGISTERED_LATER = "Rule engine: models are registered with the first evaluation: %s";
  }

  @Override
  public AbortableExecution newExecution() {
    return new AbortableExecution() {

      private volatile Thread worker;

      @Override
      public void execute(ProgramContext context) {
        worker = Thread.currentThread();
        try {
          new RuleTaskExecutor(context).execute();
        } finally {
          worker = null;
        }
      }

      @Override
      public void abort() {
        Thread running = worker;
        if (running != null) {
          running.interrupt();
        }
      }
    };
  }

  /** Stores the project's .dmn files as versions; if that fails now, the first evaluation does it. */
  @Override
  public void start() {
    try {
      Project project = Project.current();
      if (project == null) {
        return;
      }
      var client = RuleEngine.client(RuleEngineConfig.fromVariables());
      if (!client.editable()) {
        return;
      }
      ModelDeployer.deployAll(project, client, VersionStore.current());
    } catch (RuntimeException ex) {
      Ivy.log().debug(Logs.REGISTERED_LATER.formatted(ex.getMessage()));
    }
  }

  @Override
  public void editor(ProgramUiBuilder ui) {
    new RuleTaskEditor().editor(ui);
  }

  @Override
  public URI icon() {
    return URI.create("res:/webContent/logo/business-rule-task.png");
  }
}

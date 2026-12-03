package com.axonivy.utils.rule.engine.program.internal;

import java.util.ArrayList;
import java.util.List;

import com.axonivy.utils.rule.engine.dmn.DmnModelInfo;
import com.axonivy.utils.rule.engine.dmn.ProjectDmnFiles;

import ch.ivyteam.ivy.application.project.Project;
import ch.ivyteam.ivy.environment.Ivy;

/**
 * A .dmn file of the project, or of a project it requires, as the mask offers it.
 *
 * @param location where the file is, for a reader
 * @param info what the file declares; null if it cannot be read
 * @param parseError why the file cannot be read; null if it can
 */
record ProjectModel(ProjectDmnFiles.DmnFile file, String location, DmnModelInfo info, String parseError) {

  private interface Logs {
    String UNLISTABLE = "Business Rule Task: the .dmn files of the project cannot be listed";
    String NO_RELATIVE_PATH = "Business Rule Task: %s is shown with its project";
  }

  String name() {
    return file.model();
  }

  /** @return the models of the project; none if its files cannot be listed, so the mask still opens */
  static List<ProjectModel> of(Project project) {
    var models = new ArrayList<ProjectModel>();
    try {
      for (var file : ProjectDmnFiles.list(project)) {
        var dmn = ProjectDmnFiles.load(file);
        models.add(new ProjectModel(file, location(project, file), dmn.info(), dmn.parseError()));
      }
    } catch (RuntimeException ex) {
      Ivy.log().debug(Logs.UNLISTABLE, ex);
    }
    return models;
  }

  private static String location(Project project, ProjectDmnFiles.DmnFile file) {
    try {
      if (project != null && file.path().startsWith(project.directory())) {
        return file.relativePath(project.directory());
      }
    } catch (RuntimeException ex) {
      Ivy.log().debug(Logs.NO_RELATIVE_PATH.formatted(file.path()), ex);
    }
    return file.project() + "/" + file.path().getFileName();
  }
}

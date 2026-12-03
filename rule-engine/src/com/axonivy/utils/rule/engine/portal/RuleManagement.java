package com.axonivy.utils.rule.engine.portal;

import static com.axonivy.utils.rule.engine.portal.internal.RuleManagementAnswers.answer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import org.apache.commons.lang3.StringUtils;

import com.axonivy.utils.rule.engine.RuleEngine;
import com.axonivy.utils.rule.engine.dmn.DmnModelInfo;
import com.axonivy.utils.rule.engine.dmn.FieldChanges;
import com.axonivy.utils.rule.engine.dmn.ProjectDmnFiles;
import com.axonivy.utils.rule.engine.dmn.ProjectDmnFiles.DmnFile;
import com.axonivy.utils.rule.engine.dmn.UnsupportedTypes;
import com.axonivy.utils.rule.engine.engine.entity.Message;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineApiException;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineException;
import com.axonivy.utils.rule.engine.portal.internal.RuleManagementAnswers;
import com.axonivy.utils.rule.engine.version.ModelDeployer;
import com.axonivy.utils.rule.engine.version.VersionStore;
import com.axonivy.utils.rule.engine.version.entity.ModelVersion;
import com.axonivy.utils.rule.engine.version.entity.RegisterVersionRequest;
import com.axonivy.utils.rule.engine.version.entity.VersionSource;
import com.axonivy.utils.rule.engine.version.entity.VersionStatus;

import ch.ivyteam.ivy.application.app.Application;
import ch.ivyteam.ivy.environment.Ivy;

/**
 * Backend of the Portal tab "Rule Management", called through the callable sub process Portal/RuleManagement.
 * <p>The Portal does not depend on this project, so only JDK types cross (String, Integer, Boolean, List, Map). Every
 * call answers <code>result</code> and <code>error</code>: null on success, else <code>code</code> (TIMEOUT,
 * UNREACHABLE, FAILED or a {@link RuleEngineApiException} code), <code>message</code> and <code>details</code>.</p>
 */
public final class RuleManagement {

  /** Start of process/RuleEditor.p.json in rule-engine-editor. */
  public static final String EDITOR_START = "editRule(String,Number)";

  public static final String TIMEOUT = "TIMEOUT";
  public static final String UNREACHABLE = "UNREACHABLE";
  public static final String FAILED = "FAILED";

  private interface Errors {
    String NOT_LIVE = "Version %d of '%s' changes fields that the processes map, so it cannot go live: %s. Change the "
        + ".dmn file of the project the same way, map the fields in its Business Rule Tasks and deploy it; then "
        + "activate the version.";
    String NO_MODEL = "There is no model '%s', neither stored nor in a project.";
    String NO_NAME_OR_DMN = "A model name and its DMN are required.";
    String WHICH_VERSION = "Which version of '%s' is meant?";
    String THE_MODEL = "The model";
  }

  private interface Info {
    String EDITOR_LINK = "editorLink";
    String ENGINE = "engine";
    String ENGINE_DESCRIPTION = "engineDescription";
    String EDITABLE = "editable";
    String ENGINE_ERROR = "engineError";
  }

  private interface Logs {
    String NO_EDITOR_LINK = "Rule management: no link to the DMN editor";
    String UNLISTABLE_FILES = "Rule management: cannot list the .dmn files of the projects";
  }

  private RuleManagement() {}

  /**
   * @return editorLink (null without rule-engine-editor), engine (an EngineKind name), engineDescription and editable;
   *         engineError if no engine answers
   */
  public static RuleManagementAnswer info() {
    var info = new LinkedHashMap<String, Object>();
    info.put(Info.EDITOR_LINK, editorLink());
    try {
      var client = RuleEngine.client();
      info.put(Info.ENGINE, client.kind().name());
      info.put(Info.ENGINE_DESCRIPTION, client.description());
      info.put(Info.EDITABLE, client.editable());
    } catch (RuleEngineException ex) {
      info.put(Info.ENGINE, null);
      info.put(Info.EDITABLE, false);
      info.put(Info.ENGINE_ERROR, ex.getMessage());
    }
    return new RuleManagementAnswer(info, null);
  }

  /** @return the stored models and the project .dmn files not stored yet, sorted by name */
  public static RuleManagementAnswer models() {
    return answer(() -> {
      var store = VersionStore.current();
      var models = new TreeMap<String, Map<String, Object>>(String.CASE_INSENSITIVE_ORDER);
      // a decision service evaluates the project files, never the stored versions
      var stored = RuleEngine.client().editable() ? store.models() : List.<String>of();
      for (String name : stored) {
        var versions = store.versions(name);
        Integer activeVersion = active(versions).map(ModelVersion::version).orElse(null);
        var shown = activeOrNewest(versions);
        models.put(name, RuleManagementAnswers.storedModel(name, versions, activeVersion, store.describe(shown),
            pending(versions)));
      }
      for (DmnFile file : projectFiles()) {
        var model = models.computeIfAbsent(file.model(),
            name -> RuleManagementAnswers.notStoredModel(name, ProjectDmnFiles.load(file).info()));
        RuleManagementAnswers.addProjectFile(model, file);
      }
      return new ArrayList<>(models.values());
    });
  }

  /** A deployed .dmn file waiting as a draft behind a rule owner's active version. Versions newest first. */
  static Optional<ModelVersion> pending(List<ModelVersion> versions) {
    var active = active(versions);
    return versions.stream()
        .filter(version -> version.source() == VersionSource.PROJECT)
        .findFirst()
        .filter(version -> version.status() == VersionStatus.DRAFT)
        .filter(version -> active.map(live -> version.version() > live.version()).orElse(false));
  }

  static Optional<ModelVersion> active(List<ModelVersion> versions) {
    return versions.stream().filter(ModelVersion::isActive).findFirst();
  }

  /** @return the versions, newest first, each with fieldChanges: why it cannot go live */
  public static RuleManagementAnswer versions(String model) {
    return answer(() -> {
      var store = VersionStore.current();
      DmnModelInfo project = projectInfo(model);
      return store.versions(model).stream()
          .map(version -> RuleManagementAnswers.version(version, fieldChanges(project, store.describe(version))))
          .toList();
    });
  }

  /**
   * @param version null or 0 for the active (else newest) version: a callable sub process maps a null Integer to 0
   */
  public static RuleManagementAnswer content(String model, Integer version) {
    return answer(() -> {
      var store = VersionStore.current();
      boolean versionGiven = version != null && version.intValue() > 0;
      if (!versionGiven && (!store.exists(model) || !RuleEngine.client().editable())) {
        var file = projectFile(model).orElseThrow(() -> RuleEngineApiException.notFound(
            RuleEngineApiException.MODEL_NOT_FOUND, Errors.NO_MODEL.formatted(model)));
        return RuleManagementAnswers.content(model, null, ProjectDmnFiles.load(file).content(), file.project());
      }
      int shown = versionGiven ? version.intValue() : activeOrNewest(store.versions(model)).version();
      return RuleManagementAnswers.content(model, shown, store.content(model, shown), null);
    });
  }

  public static RuleManagementAnswer validate(String dmn) {
    return answer(() -> {
      var result = RuleEngine.client().validate(dmn);
      List<String> unsupported = DmnModelInfo.tryParse(dmn).map(UnsupportedTypes::of).orElse(List.of());
      var messages = new ArrayList<String>();
      result.messages().forEach(message -> messages.add(RuleManagementAnswers.text(message)));
      if (!unsupported.isEmpty()) {
        messages.add(RuleManagementAnswers.text(Message.error(UnsupportedTypes.summary(Errors.THE_MODEL, unsupported))));
      }
      return RuleManagementAnswers.validation(result.valid() && unsupported.isEmpty(), messages);
    });
  }

  /**
   * Stores a rule owner's version. A version that changes fields stays a draft even with activate, see its
   * fieldChanges; <code>created</code> is false if the same content was stored already.
   */
  public static RuleManagementAnswer save(String model, String dmn, String author, String description, Boolean activate) {
    return answer(() -> {
      if (StringUtils.isBlank(model) || StringUtils.isBlank(dmn)) {
        throw RuleEngineApiException.badRequest(RuleEngineApiException.INVALID_REQUEST, Errors.NO_NAME_OR_DMN);
      }
      List<String> changes = fieldChanges(projectInfo(model), DmnModelInfo.tryParse(dmn).orElse(null));
      var stored = ModelDeployer.register(RuleEngine.client(), VersionStore.current(), model,
          RegisterVersionRequest.builder()
              .content(dmn)
              .author(author)
              .description(StringUtils.trimToNull(description))
              .source(VersionSource.PORTAL)
              .activate(Boolean.TRUE.equals(activate) && changes.isEmpty())
              .build());
      return RuleManagementAnswers.version(stored, changes);
    });
  }

  public static RuleManagementAnswer activate(String model, Integer version, String author) {
    return answer(() -> {
      RuleEngine.client().requireEditable();
      var store = VersionStore.current();
      int number = required(model, version);
      refuseToGoLive(store, store.version(model, number));
      return RuleManagementAnswers.version(store.activate(model, number, author, null));
    });
  }

  public static RuleManagementAnswer retire(String model, Integer version) {
    return answer(() -> {
      RuleEngine.client().requireEditable();
      return RuleManagementAnswers.version(VersionStore.current().retire(model, required(model, version)));
    });
  }

  public static RuleManagementAnswer rollback(String model, String author) {
    return answer(() -> {
      RuleEngine.client().requireEditable();
      var store = VersionStore.current();
      active(store.versions(model))
          .map(ModelVersion::previousVersion)
          .ifPresent(previous -> refuseToGoLive(store, store.version(model, previous)));
      return RuleManagementAnswers.version(store.rollback(model, author));
    });
  }

  private static int required(String model, Integer version) {
    if (version == null || version.intValue() <= 0) {
      throw RuleEngineApiException.badRequest(RuleEngineApiException.INVALID_REQUEST, Errors.WHICH_VERSION.formatted(model));
    }
    return version.intValue();
  }

  private static ModelVersion activeOrNewest(List<ModelVersion> versions) {
    return active(versions).orElse(versions.get(0));
  }

  /** Checks the types again: versions stored before the type check may have unsupported ones. */
  private static void refuseToGoLive(VersionStore store, ModelVersion version) {
    DmnModelInfo info = store.describe(version);
    UnsupportedTypes.refuse(version.model(), info);
    List<String> changes = fieldChanges(projectInfo(version.model()), info);
    if (!changes.isEmpty()) {
      throw RuleEngineApiException.conflict(RuleEngineApiException.FIELDS_CHANGED,
          Errors.NOT_LIVE.formatted(version.version(), version.model(), String.join("; ", changes)),
          changes.stream().map(change -> new Message(Message.WARN, change, null, null)).toList());
    }
  }

  /** Empty without a project file: then no process maps the fields. */
  private static List<String> fieldChanges(DmnModelInfo project, DmnModelInfo version) {
    return project == null || version == null ? List.of() : FieldChanges.between(project, version);
  }

  private static DmnModelInfo projectInfo(String model) {
    return projectFile(model).map(file -> ProjectDmnFiles.load(file).info()).orElse(null);
  }

  private static Optional<DmnFile> projectFile(String model) {
    return projectFiles().stream().filter(file -> file.model().equals(model)).findFirst();
  }

  static String editorLink() {
    try {
      return Ivy.wf().findProcessStartsBySignature(EDITOR_START).stream()
          .findFirst()
          .map(start -> start.getLink().getRelative())
          .orElse(null);
    } catch (RuntimeException ex) {
      Ivy.log().debug(Logs.NO_EDITOR_LINK, ex);
      return null;
    }
  }

  /** The first project with a model wins. */
  private static List<DmnFile> projectFiles() {
    try {
      var files = new ArrayList<DmnFile>();
      Application.current().projects().all()
          .flatMap(project -> ProjectDmnFiles.filesOf(project).stream())
          .filter(file -> files.stream().noneMatch(known -> known.model().equals(file.model())))
          .forEach(files::add);
      return files;
    } catch (RuntimeException ex) {
      Ivy.log().warn(Logs.UNLISTABLE_FILES, ex);
      return List.of();
    }
  }
}

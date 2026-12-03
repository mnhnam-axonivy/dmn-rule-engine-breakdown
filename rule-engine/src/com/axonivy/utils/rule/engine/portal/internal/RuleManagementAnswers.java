package com.axonivy.utils.rule.engine.portal.internal;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import org.apache.commons.lang3.StringUtils;

import com.axonivy.utils.rule.engine.dmn.DmnModelInfo;
import com.axonivy.utils.rule.engine.dmn.ProjectDmnFiles.DmnFile;
import com.axonivy.utils.rule.engine.engine.entity.Message;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineApiException;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineTimeoutException;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineUnreachableException;
import com.axonivy.utils.rule.engine.portal.RuleManagement;
import com.axonivy.utils.rule.engine.portal.RuleManagementAnswer;
import com.axonivy.utils.rule.engine.version.entity.ModelVersion;

import ch.ivyteam.ivy.environment.Ivy;

public final class RuleManagementAnswers {

  private interface Logs {
    String FAILED_CALL = "Rule management: the call failed";
  }

  private RuleManagementAnswers() {}

  public static RuleManagementAnswer answer(Supplier<Object> call) {
    try {
      return new RuleManagementAnswer(call.get(), null);
    } catch (RuleEngineTimeoutException ex) {
      return failure(RuleManagement.TIMEOUT, ex.getMessage(), List.of());
    } catch (RuleEngineUnreachableException ex) {
      return failure(RuleManagement.UNREACHABLE, ex.getMessage(), List.of());
    } catch (RuleEngineApiException ex) {
      return failure(ex.code(), ex.getMessage(), ex.details().stream().map(RuleManagementAnswers::text).toList());
    } catch (IllegalStateException ex) {
      return failure(RuleManagement.FAILED, ex.getMessage(), List.of());
    } catch (RuntimeException ex) {
      Ivy.log().error(Logs.FAILED_CALL, ex);
      return failure(RuleManagement.FAILED, StringUtils.defaultIfBlank(ex.getMessage(), ex.getClass().getSimpleName()),
          List.of());
    }
  }

  public static Map<String, Object> storedModel(String name, List<ModelVersion> versions, Integer activeVersion,
      DmnModelInfo shownInfo, Optional<ModelVersion> pending) {
    var model = new LinkedHashMap<String, Object>();
    model.put("name", name);
    model.put("stored", true);
    model.put("activeVersion", activeVersion);
    model.put("latestVersion", versions.get(0).version());
    model.put("versionCount", versions.size());
    model.put("decisions", decisionNames(shownInfo));
    pending.ifPresent(version -> {
      model.put("pendingVersion", version.version());
      model.put("pendingFrom", version.author());
    });
    return model;
  }

  public static Map<String, Object> notStoredModel(String name, DmnModelInfo info) {
    var model = new LinkedHashMap<String, Object>();
    model.put("name", name);
    model.put("stored", false);
    model.put("versionCount", 0);
    model.put("decisions", decisionNames(info));
    return model;
  }

  public static void addProjectFile(Map<String, Object> model, DmnFile file) {
    model.putIfAbsent("project", file.project());
    model.putIfAbsent("file", file.path().getFileName().toString());
  }

  /** @param version null for a project file */
  public static Map<String, Object> content(String model, Integer version, String dmn, String project) {
    var content = new LinkedHashMap<String, Object>();
    content.put("model", model);
    content.put("version", version);
    if (project != null) {
      content.put("project", project);
    }
    content.put("dmn", dmn);
    return content;
  }

  public static Map<String, Object> validation(boolean valid, List<String> messages) {
    var validation = new LinkedHashMap<String, Object>();
    validation.put("valid", valid);
    validation.put("messages", messages);
    return validation;
  }

  public static Map<String, Object> version(ModelVersion version) {
    var map = new LinkedHashMap<String, Object>();
    map.put("model", version.model());
    map.put("version", version.version());
    map.put("status", version.status() == null ? null : version.status().name());
    map.put("source", version.source() == null ? null : version.source().name());
    map.put("author", version.author());
    map.put("description", version.description());
    map.put("createdAt", text(version.createdAt()));
    map.put("effectiveDate", text(version.effectiveDate()));
    map.put("activatedBy", version.activatedBy());
    map.put("previousVersion", version.previousVersion());
    map.put("created", version.created());
    return map;
  }

  public static Map<String, Object> version(ModelVersion version, List<String> fieldChanges) {
    var map = version(version);
    map.put("fieldChanges", fieldChanges);
    return map;
  }

  public static String text(Message message) {
    String severity = StringUtils.defaultIfBlank(message.severity(), Message.ERROR);
    String source = StringUtils.isBlank(message.sourceId()) ? "" : " (" + message.sourceId() + ")";
    return severity + ": " + message.message() + source;
  }

  private static List<String> decisionNames(DmnModelInfo info) {
    return info == null ? List.of() : info.decisionNames();
  }

  private static RuleManagementAnswer failure(String code, String message, List<String> details) {
    var error = new LinkedHashMap<String, Object>();
    error.put("code", code);
    error.put("message", message);
    error.put("details", details);
    return new RuleManagementAnswer(null, error);
  }

  private static String text(OffsetDateTime time) {
    return time == null ? null : time.toString();
  }
}

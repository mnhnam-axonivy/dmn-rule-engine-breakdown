package com.axonivy.utils.rule.engine.version;

import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

import com.axonivy.utils.rule.engine.dmn.DmnModelInfo;
import com.axonivy.utils.rule.engine.dmn.internal.DmnHash;
import com.axonivy.utils.rule.engine.engine.exception.RuleEngineApiException;
import com.axonivy.utils.rule.engine.version.entity.ModelVersion;
import com.axonivy.utils.rule.engine.version.entity.RegisterVersionRequest;
import com.axonivy.utils.rule.engine.version.entity.VersionSource;
import com.axonivy.utils.rule.engine.version.entity.VersionStatus;
import com.axonivy.utils.rule.engine.version.internal.ModelIndex;
import com.axonivy.utils.rule.engine.version.internal.ModelInfoCache;
import com.axonivy.utils.rule.engine.version.internal.VersionFiles;
import com.axonivy.utils.rule.engine.version.internal.VersionLifecycle;

import ch.ivyteam.ivy.environment.Ivy;

/**
 * Changes are serialized within this engine only. In a cluster, the file area has to be on a shared file system, and
 * two nodes changing the same model at the same moment are not coordinated.
 */
public final class VersionStore {

  private static final Pattern MODEL_NAME = Pattern.compile("[A-Za-z0-9](?:[A-Za-z0-9._-]{0,198}[A-Za-z0-9_-])?");
  private static final Object CHANGES = new Object();

  private interface Errors {
    String NO_CONTENT = "The request needs the DMN file in 'content'.";
    String NOT_A_DRAFT = "Only a draft can be approved. Version %d of '%s' is %s.";
    String RETIRE_ACTIVE = "Version %d of '%s' is active. Activate another version or roll back before retiring it.";
    String FIRST_ACTIVE = "Version %d of '%s' is the first active version, there is nothing to roll back to.";
    String NO_VERSION = "Model '%s' has no version %d.";
    String NO_MODEL = "There is no model '%s'.";
    String NO_ACTIVE_VERSION = "Model '%s' has no active version. Activate one of its versions first.";
    String INVALID_NAME = "Invalid model name '%s'. Use letters, digits, '.', '_' and '-' (max. 200 characters, not "
        + "ending with '.').";
  }

  private interface Logs {
    String STORED = "Rule engine: stored version %d of model '%s' (source %s, %s)";
  }

  private final VersionFiles files;

  private VersionStore(VersionFiles files) {
    this.files = files;
  }

  public static VersionStore current() {
    return new VersionStore(VersionFiles.ofApplication());
  }

  public Path directory() {
    return files.root();
  }

  /**
   * Stores the content as a new version of the model. Content that is stored already is not stored again: its version
   * is answered, with <code>created</code> false. The content is not checked here, the DMN engine checks it
   * before: see {@link com.axonivy.utils.rule.engine.version.ModelDeployer}.
   */
  public ModelVersion register(String model, RegisterVersionRequest request) {
    requireValidName(model);
    if (request == null || request.content() == null || request.content().isBlank()) {
      throw RuleEngineApiException.badRequest(RuleEngineApiException.INVALID_REQUEST, Errors.NO_CONTENT);
    }
    String content = request.content();
    String hash = DmnHash.of(content);
    VersionSource source = request.source() == null ? VersionSource.API : request.source();
    synchronized (CHANGES) {
      var index = files.read(model).orElseGet(() -> ModelIndex.of(model));
      boolean changed = VersionLifecycle.activateDue(index);
      var existing = stored(model, index, hash);
      var entry = existing.orElseGet(() -> newVersion(model, index, request, source, content));
      if (VersionLifecycle.shouldActivate(request, source, entry, index)) {
        VersionLifecycle.activate(index, entry, request.author(), request.effectiveDate(), false);
        changed = true;
      }
      if (changed || existing.isEmpty()) {
        files.write(model, index);
      }
      if (existing.isEmpty()) {
        Ivy.log().info(Logs.STORED.formatted(entry.version, model, entry.source, entry.status));
      }
      return entry.toApi(model, existing.isEmpty());
    }
  }

  public ModelVersion approve(String model, int version) {
    return change(model, index -> {
      var entry = require(index, model, version);
      if (entry.status != VersionStatus.DRAFT) {
        throw invalidState(Errors.NOT_A_DRAFT.formatted(version, model, entry.status.name().toLowerCase()));
      }
      entry.status = VersionStatus.APPROVED;
      return entry;
    });
  }

  /** Makes a version live, now or at the effective date. The version that was active is retired. */
  public ModelVersion activate(String model, int version, String user, OffsetDateTime effectiveDate) {
    return change(model, index -> {
      var entry = require(index, model, version);
      VersionLifecycle.activate(index, entry, user, effectiveDate, false);
      return entry;
    });
  }

  public ModelVersion retire(String model, int version) {
    return change(model, index -> {
      var entry = require(index, model, version);
      if (entry.status == VersionStatus.ACTIVE) {
        throw invalidState(Errors.RETIRE_ACTIVE.formatted(version, model));
      }
      if (entry.status == VersionStatus.APPROVED) {
        entry.effectiveDate = null; // a planned activation is cancelled; a version that was live keeps its date
      }
      entry.status = VersionStatus.RETIRED;
      return entry;
    });
  }

  /** Activates the version that was active before the current one. */
  public ModelVersion rollback(String model, String user) {
    return change(model, index -> {
      var active = index.active().orElseThrow(() -> noActiveVersion(model));
      if (active.previousVersion == null) {
        throw invalidState(Errors.FIRST_ACTIVE.formatted(active.version, model));
      }
      var previous = require(index, model, active.previousVersion);
      VersionLifecycle.activate(index, previous, user, null, true);
      return previous;
    });
  }

  public void delete(String model) {
    synchronized (CHANGES) {
      index(model);
      files.delete(model);
    }
  }

  public List<String> models() {
    return files.models().stream().filter(VersionStore::isValidName).toList();
  }

  public boolean exists(String model) {
    return isValidName(model) && files.read(model).isPresent();
  }

  public List<ModelVersion> versions(String model) {
    return index(model).newestFirst().stream().map(entry -> entry.toApi(model, null)).toList();
  }

  public ModelVersion version(String model, int version) {
    return require(index(model), model, version).toApi(model, null);
  }

  public String content(String model, int version) {
    require(index(model), model, version);
    return files.content(model, version);
  }

  /**
   * @return the version that answers evaluations. A version whose effective date has been reached is activated
   *         first.
   * @throws RuleEngineApiException MODEL_NOT_FOUND or NO_ACTIVE_VERSION
   */
  public ModelVersion active(String model) {
    var index = index(model);
    return index.active().orElseThrow(() -> noActiveVersion(model)).toApi(model, null);
  }

  /** @return what a version decides and needs, read from its DMN file; null if the file cannot be read as DMN */
  public DmnModelInfo describe(ModelVersion version) {
    return ModelInfoCache.of(content(version.model(), version.version()));
  }

  /** @return the versions of the model, with the versions whose effective date has been reached activated */
  private ModelIndex index(String model) {
    requireValidName(model);
    var index = files.read(model).orElseThrow(() -> modelNotFound(model));
    if (index.due(VersionLifecycle.now()).isEmpty()) {
      return index;
    }
    synchronized (CHANGES) {
      var current = files.read(model).orElseThrow(() -> modelNotFound(model));
      if (VersionLifecycle.activateDue(current)) {
        files.write(model, current);
      }
      return current;
    }
  }

  private ModelVersion change(String model, Function<ModelIndex, ModelIndex.Entry> change) {
    requireValidName(model);
    synchronized (CHANGES) {
      var index = files.read(model).orElseThrow(() -> modelNotFound(model));
      VersionLifecycle.activateDue(index);
      var changed = change.apply(index);
      files.write(model, index);
      return changed.toApi(model, null);
    }
  }

  private ModelIndex.Entry newVersion(String model, ModelIndex index, RegisterVersionRequest request,
      VersionSource source, String content) {
    var entry = new ModelIndex.Entry();
    entry.version = index.nextVersion();
    entry.status = VersionStatus.DRAFT;
    entry.source = source;
    entry.author = request.author();
    entry.description = request.description();
    entry.createdAt = VersionLifecycle.now();
    files.writeContent(model, entry.version, content);
    index.versions.add(entry);
    return entry;
  }

  /** @return the newest version whose DMN file has this content, line endings ignored */
  private Optional<ModelIndex.Entry> stored(String model, ModelIndex index, String hash) {
    return index.newestFirst().stream()
        .filter(entry -> hash.equals(DmnHash.of(files.content(model, entry.version))))
        .findFirst();
  }

  private static ModelIndex.Entry require(ModelIndex index, String model, int version) {
    return index.find(version).orElseThrow(
        () -> RuleEngineApiException.notFound(RuleEngineApiException.VERSION_NOT_FOUND, Errors.NO_VERSION.formatted(model, version)));
  }

  private static boolean isValidName(String model) {
    return model != null && MODEL_NAME.matcher(model).matches();
  }

  private static void requireValidName(String model) {
    if (!isValidName(model)) {
      throw RuleEngineApiException.badRequest(RuleEngineApiException.INVALID_REQUEST, Errors.INVALID_NAME.formatted(model));
    }
  }

  private static RuleEngineApiException modelNotFound(String model) {
    return RuleEngineApiException.notFound(RuleEngineApiException.MODEL_NOT_FOUND, Errors.NO_MODEL.formatted(model));
  }

  private static RuleEngineApiException noActiveVersion(String model) {
    return RuleEngineApiException.conflict(RuleEngineApiException.NO_ACTIVE_VERSION, Errors.NO_ACTIVE_VERSION.formatted(model));
  }

  private static RuleEngineApiException invalidState(String message) {
    return RuleEngineApiException.conflict(RuleEngineApiException.INVALID_STATE, message);
  }
}

package com.axonivy.utils.rule.engine.version.internal;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import com.axonivy.utils.rule.engine.version.entity.RegisterVersionRequest;
import com.axonivy.utils.rule.engine.version.entity.VersionSource;
import com.axonivy.utils.rule.engine.version.entity.VersionStatus;

import ch.ivyteam.ivy.environment.Ivy;

/**
 * The life cycle of the versions of a model: draft, approved, active, retired. At most one version is active; a
 * version with an effective date goes live with the first read after it.
 */
public final class VersionLifecycle {

  private interface Logs {
    String EFFECTIVE = "Rule engine: version %d of model '%s' reached its effective date";
  }

  private VersionLifecycle() {}

  /**
   * The source of truth rule.
   * <ul>
   * <li>An explicit choice of the caller always wins.</li>
   * <li>The first version of a model goes live at once.</li>
   * <li>A project deployment goes live as long as the active version also came from a project.</li>
   * <li>Everything else stays a draft: a version activated from the Portal is never overwritten by a deployment.</li>
   * </ul>
   */
  public static boolean shouldActivate(RegisterVersionRequest request, VersionSource source, ModelIndex.Entry candidate,
      ModelIndex index) {
    if (candidate.status == VersionStatus.ACTIVE) {
      return false;
    }
    if (request.activate() != null) {
      return request.activate();
    }
    if (request.effectiveDate() != null) {
      return true; // an effective date is a request to go live at that time
    }
    var active = index.active();
    if (active.isEmpty()) {
      return true;
    }
    return source == VersionSource.PROJECT && active.get().source == VersionSource.PROJECT;
  }

  /** @return whether a version reached its effective date and went live */
  public static boolean activateDue(ModelIndex index) {
    var due = index.due(now());
    for (var entry : due) {
      // live from its effective date: no evaluation ran in between, this read is the first after it
      goLive(index, entry, entry.activatedBy, entry.effectiveDate, false);
      Ivy.log().info(Logs.EFFECTIVE.formatted(entry.version, index.model));
    }
    return !due.isEmpty();
  }

  /** Makes a version live, now or at the effective date. The version that was active is retired. */
  public static void activate(ModelIndex index, ModelIndex.Entry entry, String user, OffsetDateTime effectiveDate,
      boolean rollback) {
    if (entry.status == VersionStatus.ACTIVE) {
      return;
    }
    var now = now();
    if (effectiveDate != null && effectiveDate.isAfter(now)) {
      // goes live later: the first read after the effective date activates it
      entry.status = VersionStatus.APPROVED;
      entry.effectiveDate = effectiveDate.withOffsetSameInstant(ZoneOffset.UTC);
      entry.activatedBy = user;
      return;
    }
    goLive(index, entry, user, now, rollback);
  }

  /** Times are stored in UTC. */
  public static OffsetDateTime now() {
    return OffsetDateTime.now(ZoneOffset.UTC);
  }

  private static void goLive(ModelIndex index, ModelIndex.Entry entry, String user, OffsetDateTime from,
      boolean rollback) {
    var current = index.active();
    current.ifPresent(active -> active.status = VersionStatus.RETIRED);
    if (!rollback) {
      // a rollback keeps the history of the target, so repeated rollbacks walk further back
      entry.previousVersion = current.map(active -> active.version).orElse(null);
    }
    entry.status = VersionStatus.ACTIVE;
    entry.effectiveDate = from;
    entry.activatedBy = user;
  }
}

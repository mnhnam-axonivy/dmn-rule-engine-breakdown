package com.axonivy.utils.rule.engine.version.entity;

import java.time.OffsetDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

/**
 * @param effectiveDate when the version went live, or goes live if its activation is planned
 * @param created only on registration: false if the same content was already stored
 */
@JsonInclude(Include.NON_NULL)
public record ModelVersion(
    String model,
    int version,
    VersionStatus status,
    VersionSource source,
    String author,
    String description,
    OffsetDateTime createdAt,
    OffsetDateTime effectiveDate,
    String activatedBy,
    Integer previousVersion,
    Boolean created) {

  @JsonIgnore
  public boolean isActive() {
    return status == VersionStatus.ACTIVE;
  }
}

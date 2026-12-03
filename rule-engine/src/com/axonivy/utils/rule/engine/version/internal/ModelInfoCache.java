package com.axonivy.utils.rule.engine.version.internal;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import com.axonivy.utils.rule.engine.dmn.DmnModelInfo;
import com.axonivy.utils.rule.engine.dmn.internal.DmnHash;

/** What the versions read last decide and need, by the hash of their file: a version is parsed once. */
public final class ModelInfoCache {

  private static final int CACHED_VERSIONS = 100;
  private static final Map<String, DmnModelInfo> INFOS = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
    private static final long serialVersionUID = 1L;

    @Override
    protected boolean removeEldestEntry(Map.Entry<String, DmnModelInfo> eldest) {
      return size() > CACHED_VERSIONS;
    }
  });

  private ModelInfoCache() {}

  /**
   * By content, not by version: a model that is deleted and stored again starts with version 1 again.
   *
   * @return what the DMN file declares; null if it cannot be read as DMN
   */
  public static DmnModelInfo of(String content) {
    String hash = DmnHash.of(content);
    DmnModelInfo known = INFOS.get(hash);
    if (known != null) {
      return known;
    }
    DmnModelInfo info = DmnModelInfo.tryParse(content).orElse(null);
    if (info != null) {
      INFOS.put(hash, info);
    }
    return info;
  }
}

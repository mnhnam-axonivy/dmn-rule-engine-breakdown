package com.axonivy.utils.rule.engine.dmn.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** The fingerprint of the content of a DMN file: the same for the same content, whatever its line endings. */
public final class DmnHash {

  private static final String ALGORITHM = "SHA-256";

  private DmnHash() {}

  public static String of(String content) {
    try {
      String normalized = content.replace("\r\n", "\n").replace('\r', '\n').strip();
      return HexFormat.of().formatHex(MessageDigest.getInstance(ALGORITHM).digest(normalized.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException(ex);
    }
  }
}

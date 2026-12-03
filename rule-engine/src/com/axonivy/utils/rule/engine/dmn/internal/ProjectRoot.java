package com.axonivy.utils.rule.engine.dmn.internal;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import ch.ivyteam.ivy.environment.Ivy;

/**
 * Where the files of a project are. In the Designer that is the folder of the project. An engine keeps a deployed
 * project packed: {@link ch.ivyteam.ivy.application.project.Project#directory()} is then its .iar file, a zip with the
 * files of the project under META-INF/ivy. Paths into it can be read like any other; they cannot be written.
 */
public final class ProjectRoot {

  /** Where an .iar keeps the files of the project. */
  private static final String PACKED_ROOT = "/META-INF/ivy";
  private static final String ZIP_ROOT = "/";
  /** The .iar files of deployed projects, opened as zip file systems. */
  private static final Map<Path, FileSystem> PACKED = new ConcurrentHashMap<>();

  private interface Logs {
    String UNREADABLE_PACKED = "Cannot read the packed project %s";
  }

  private ProjectRoot() {}

  /**
   * @param directory the directory of the project, or its .iar file
   * @return the root of the files, or null if there is none
   */
  public static Path of(Path directory) {
    if (directory == null) {
      return null;
    }
    if (Files.isDirectory(directory)) {
      return directory;
    }
    if (!Files.isRegularFile(directory)) {
      return null;
    }
    FileSystem packed = PACKED.computeIfAbsent(directory.toAbsolutePath().normalize(), ProjectRoot::open);
    if (packed == null) {
      return null;
    }
    Path files = packed.getPath(PACKED_ROOT);
    return Files.isDirectory(files) ? files : packed.getPath(ZIP_ROOT);
  }

  private static FileSystem open(Path iar) {
    try {
      // stays open: a deployed version of a project never changes, a new one is a new file
      return FileSystems.newFileSystem(iar);
    } catch (IOException | RuntimeException ex) {
      Ivy.log().warn(Logs.UNREADABLE_PACKED.formatted(iar), ex);
      return null;
    }
  }
}

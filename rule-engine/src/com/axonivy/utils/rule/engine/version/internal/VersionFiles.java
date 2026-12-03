package com.axonivy.utils.rule.engine.version.internal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import com.axonivy.utils.rule.engine.utils.JsonUtils;

import ch.ivyteam.ivy.scripting.objects.File;

/**
 * <pre>
 * rule-engine/discount/versions.json
 * rule-engine/discount/1.dmn
 * rule-engine/discount/2.dmn
 * </pre>
 */
public final class VersionFiles {

  private interface FileNames {
    String ROOT = "rule-engine";
    String INDEX = "versions.json";
    String DMN_EXTENSION = ".dmn";
    String TEMPORARY = ".tmp";
  }

  private interface Errors {
    String NO_FILE_AREA = "Cannot find the file area of the application";
    String UNLISTABLE = "Cannot list the models in %s";
    String UNREADABLE = "Cannot read %s";
    String UNWRITABLE = "Cannot write %s";
    String UNDELETABLE = "Cannot delete %s";
  }

  /** The last read of each versions.json, read again once the file changed. */
  private static final Map<Path, Cached> READS = new ConcurrentHashMap<>();

  private record Cached(FileTime modified, long size, ModelIndex index) {}

  private final Path root;

  public VersionFiles(Path root) {
    this.root = root;
  }

  /** The folder in the file area of the current application, where IvyScript files are stored too. */
  public static VersionFiles ofApplication() {
    try {
      return new VersionFiles(new File(FileNames.ROOT, false).getJavaFile().toPath().toAbsolutePath());
    } catch (IOException ex) {
      throw new UncheckedIOException(Errors.NO_FILE_AREA, ex);
    }
  }

  public Path root() {
    return root;
  }

  public List<String> models() {
    if (!Files.isDirectory(root)) {
      return List.of();
    }
    try (Stream<Path> folders = Files.list(root)) {
      return folders.filter(folder -> Files.isRegularFile(folder.resolve(FileNames.INDEX)))
          .map(folder -> folder.getFileName().toString())
          .sorted(String.CASE_INSENSITIVE_ORDER)
          .toList();
    } catch (IOException ex) {
      throw new UncheckedIOException(Errors.UNLISTABLE.formatted(root), ex);
    }
  }

  public Optional<ModelIndex> read(String model) {
    Path index = folder(model).resolve(FileNames.INDEX);
    try {
      var modified = Files.getLastModifiedTime(index);
      long size = Files.size(index);
      var cached = READS.get(index);
      if (cached == null || !cached.modified().equals(modified) || cached.size() != size) {
        var modelIndex = JsonUtils.fromJson(Files.readString(index, StandardCharsets.UTF_8), ModelIndex.class);
        cached = new Cached(modified, size, modelIndex);
        READS.put(index, cached);
      }
      return Optional.of(cached.index().copy());
    } catch (NoSuchFileException ex) {
      READS.remove(index);
      return Optional.empty();
    } catch (IOException ex) {
      throw new UncheckedIOException(Errors.UNREADABLE.formatted(index), ex);
    }
  }

  /** Replaces versions.json in one step: a reader sees the old or the new file, never half of it. */
  public void write(String model, ModelIndex index) {
    Path target = folder(model).resolve(FileNames.INDEX);
    String json = JsonUtils.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(index);
    try {
      Files.createDirectories(target.getParent());
      Path temporary = target.resolveSibling(FileNames.INDEX + FileNames.TEMPORARY);
      Files.writeString(temporary, json, StandardCharsets.UTF_8);
      try {
        Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException ex) {
        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
      }
      READS.remove(target);
    } catch (IOException ex) {
      throw new UncheckedIOException(Errors.UNWRITABLE.formatted(target), ex);
    }
  }

  public String content(String model, int version) {
    Path file = dmn(model, version);
    try {
      return Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException ex) {
      throw new UncheckedIOException(Errors.UNREADABLE.formatted(file), ex);
    }
  }

  /** Written before versions.json names the version: a version that is listed always has its file. */
  public void writeContent(String model, int version, String content) {
    Path file = dmn(model, version);
    try {
      Files.createDirectories(file.getParent());
      Files.writeString(file, content, StandardCharsets.UTF_8);
    } catch (IOException ex) {
      throw new UncheckedIOException(Errors.UNWRITABLE.formatted(file), ex);
    }
  }

  public void delete(String model) {
    Path folder = folder(model);
    if (!Files.exists(folder)) {
      return;
    }
    try (Stream<Path> paths = Files.walk(folder)) {
      var deepestFirst = new ArrayList<>(paths.sorted(Comparator.reverseOrder()).toList());
      for (Path path : deepestFirst) {
        Files.delete(path);
      }
    } catch (IOException ex) {
      throw new UncheckedIOException(Errors.UNDELETABLE.formatted(folder), ex);
    }
    READS.remove(folder.resolve(FileNames.INDEX));
  }

  private Path folder(String model) {
    return root.resolve(model);
  }

  private Path dmn(String model, int version) {
    return folder(model).resolve(version + FileNames.DMN_EXTENSION);
  }
}

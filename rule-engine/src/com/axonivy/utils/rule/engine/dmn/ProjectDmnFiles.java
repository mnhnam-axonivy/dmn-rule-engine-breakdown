package com.axonivy.utils.rule.engine.dmn;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import com.axonivy.utils.rule.engine.dmn.internal.DmnHash;
import com.axonivy.utils.rule.engine.dmn.internal.ProjectRoot;

import ch.ivyteam.ivy.application.app.Application;
import ch.ivyteam.ivy.application.project.Project;
import ch.ivyteam.ivy.environment.Ivy;

public final class ProjectDmnFiles {

  public static final String DMN_FOLDER = "dmn";
  public static final String DMN_EXTENSION = ".dmn";
  private static final int MAX_DEPTH = 8;
  private static final long LISTING_TTL_MILLIS = 3000;
  /** They hold copies, not sources; hidden folders are skipped too. */
  private static final Set<String> IGNORED_FOLDERS = Set.of("target", "classes", "node_modules");

  private interface Errors {
    String UNREADABLE = "Cannot read %s";
  }

  private interface Logs {
    String UNLISTABLE = "Cannot list the .dmn files of project %s";
  }

  /**
   * @param model the file name without extension
   * @param application e.g. "invoice-app v3"
   */
  public record DmnFile(String model, Path path, String project, String projectVersion, String application) {

    public String relativePath(Path projectDirectory) {
      return projectDirectory.relativize(path).toString().replace('\\', '/');
    }
  }

  /**
   * @param hash ignores line endings
   * @param info null if the file cannot be parsed
   */
  public record LoadedDmn(DmnFile file, String content, String hash, DmnModelInfo info, String parseError) {}

  private record Listing(long loadedAt, List<DmnFile> files) {}

  private record CachedContent(long lastModified, long size, LoadedDmn loaded) {}

  private static final Map<Long, Listing> LISTINGS = new ConcurrentHashMap<>();
  private static final Map<Path, CachedContent> CONTENTS = new ConcurrentHashMap<>();

  private ProjectDmnFiles() {}

  /** The files of the project and its required projects; the project's own win on equal names. */
  public static List<DmnFile> list(Project project) {
    if (project == null) {
      return List.of();
    }
    var cached = LISTINGS.get(project.id());
    if (cached != null && System.currentTimeMillis() - cached.loadedAt() < LISTING_TTL_MILLIS) {
      return cached.files();
    }
    var files = new ArrayList<DmnFile>();
    Stream.concat(Stream.of(project), project.allRequiredProjects())
        .forEach(source -> filesOf(source).stream()
            .filter(file -> files.stream().noneMatch(known -> known.model().equals(file.model())))
            .forEach(files::add));
    var listing = List.copyOf(files);
    LISTINGS.put(project.id(), new Listing(System.currentTimeMillis(), listing));
    return listing;
  }

  public static Optional<DmnFile> find(Project project, String model) {
    return list(project).stream().filter(file -> file.model().equals(model)).findFirst();
  }

  /** Falls back to any project of the application: the Portal calls without a rule project. */
  public static Optional<DmnFile> findInApplication(String model) {
    Optional<DmnFile> own = find(currentProject(), model);
    if (own.isPresent()) {
      return own;
    }
    try {
      return Application.current().projects().all()
          .flatMap(project -> filesOf(project).stream())
          .filter(file -> file.model().equals(model))
          .findFirst();
    } catch (RuntimeException ex) {
      return Optional.empty();
    }
  }

  private static Project currentProject() {
    try {
      return Project.current();
    } catch (RuntimeException ex) {
      return null;
    }
  }

  public static void refresh() {
    LISTINGS.clear();
  }

  /** Without the required projects. */
  public static List<DmnFile> filesOf(Project project) {
    Path root = ProjectRoot.of(project.directory());
    if (root == null) {
      return List.of();
    }
    try (Stream<Path> paths = Files.walk(root, MAX_DEPTH)) {
      return paths
          .filter(path -> path.getFileName() != null && path.getFileName().toString().endsWith(DMN_EXTENSION))
          .filter(path -> !isIgnored(root.relativize(path)))
          .filter(Files::isRegularFile)
          .sorted()
          .map(path -> new DmnFile(modelName(path), path, project.name(), version(project), application(project)))
          .toList();
    } catch (IOException | RuntimeException ex) {
      Ivy.log().warn(Logs.UNLISTABLE.formatted(project.name()), ex);
      return List.of();
    }
  }

  public static LoadedDmn load(DmnFile file) {
    try {
      long lastModified = Files.getLastModifiedTime(file.path()).toMillis();
      long size = Files.size(file.path());
      var cached = CONTENTS.get(file.path());
      if (cached != null && cached.lastModified() == lastModified && cached.size() == size) {
        return cached.loaded();
      }
      String content = Files.readString(file.path(), StandardCharsets.UTF_8);
      var loaded = parsed(file, content);
      CONTENTS.put(file.path(), new CachedContent(lastModified, size, loaded));
      return loaded;
    } catch (IOException ex) {
      throw new IllegalStateException(Errors.UNREADABLE.formatted(file.path()), ex);
    }
  }

  private static LoadedDmn parsed(DmnFile file, String content) {
    try {
      return new LoadedDmn(file, content, DmnHash.of(content), DmnModelInfo.parse(content), null);
    } catch (IllegalArgumentException ex) {
      return new LoadedDmn(file, content, DmnHash.of(content), null, ex.getMessage());
    }
  }

  public static String modelName(Path path) {
    String fileName = path.getFileName().toString();
    return fileName.substring(0, fileName.length() - DMN_EXTENSION.length());
  }

  private static boolean isIgnored(Path relativePath) {
    for (Path segment : relativePath) {
      String folder = segment.toString();
      if (IGNORED_FOLDERS.contains(folder) || folder.startsWith(".")) {
        return true;
      }
    }
    return false;
  }

  private static String version(Project project) {
    try {
      return project.mavenCoordinates().version();
    } catch (RuntimeException ex) {
      return null;
    }
  }

  private static String application(Project project) {
    try {
      var application = project.app();
      return application.name() + " v" + application.version();
    } catch (RuntimeException ex) {
      return project.name();
    }
  }
}

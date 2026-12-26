package pl.a4code.jetbrains.meshorbit;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class ExternalAppLauncher {
    private static final Set<String> FILE_CODES = Set.of("%f", "%F", "%u", "%U");
    private static final Set<String> SHELLS = Set.of("sh", "bash", "zsh", "dash", "fish", "env", "cmd.exe", "powershell.exe");
    private static final Pattern EXEC_TOKEN = Pattern.compile("\"(?:[^\"\\\\]|\\\\.)*\"|[^\\s\"]+");

    private final Map<String, String> environment;
    private final Path home;
    private final String os;
    private final List<Path> searchPath;
    private final List<Path> flatpakRoots;

    ExternalAppLauncher(Map<String, String> environment, Path home, String os) {
        this.environment = environment;
        this.home = home;
        this.os = os;
        this.searchPath = pathList(environment.get("PATH"), File.pathSeparator);
        this.flatpakRoots = List.of(home.resolve(".local/share/flatpak"), Path.of("/var/lib/flatpak"));
    }

    private static ExternalAppLauncher system() {
        return new ExternalAppLauncher(System.getenv(), Path.of(System.getProperty("user.home")), System.getProperty("os.name"));
    }

    static List<InstalledApp> findFor(Path source) {
        return system().find(source);
    }

    static Path findNativeBlender() throws IOException {
        LaunchSpec spec = system().locate(ExternalApp.BLENDER, false);
        return spec == null ? null : spec.executable();
    }

    List<InstalledApp> find(Path source) {
        Path original = source.toAbsolutePath().normalize();
        if (!Files.isRegularFile(original)) return List.of();
        List<InstalledApp> installed = new ArrayList<>();
        for (ExternalApp app : ExternalApp.values()) {
            if (!app.accepts(original)) continue;
            try {
                LaunchSpec spec = locate(app, true);
                if (spec != null) installed.add(new InstalledApp(app, original, spec));
            } catch (IOException ignored) {
                // A stale or invalid override does not represent an available GUI application.
            }
        }
        return List.copyOf(installed);
    }

    private LaunchSpec locate(ExternalApp app, boolean allowFlatpak) throws IOException {
        String override = environment.get(app.override);
        if (override != null && !override.isBlank()) {
            Path executable = parsePath(override);
            if (executable != null && isExecutable(executable.toAbsolutePath())) {
                return LaunchSpec.direct(executable.toAbsolutePath());
            }
            throw new IOException(app.override + " must point to a " + app.label() + " executable.");
        }
        if (os.startsWith("Linux") && allowFlatpak) {
            LaunchSpec desktop = findDesktop(app, true);
            if (desktop != null) return desktop;
        }
        for (String command : app.commands) {
            String name = os.startsWith("Windows") ? command + ".exe" : command;
            Path executable = resolveExecutable(name);
            if (executable != null) return LaunchSpec.direct(executable);
            executable = home.resolve(".local/bin").resolve(name);
            if (isExecutable(executable)) return LaunchSpec.direct(executable);
        }
        for (Path candidate : standardLocations(app)) {
            if (isExecutable(candidate)) return LaunchSpec.direct(candidate);
        }
        return os.startsWith("Linux") && !allowFlatpak ? findDesktop(app, false) : null;
    }

    private LaunchSpec findDesktop(ExternalApp app, boolean allowFlatpak) {
        for (Path root : desktopRoots()) {
            for (String id : app.desktopFiles) {
                LaunchSpec spec = readDesktop(app, root.resolve("applications").resolve(id));
                if (spec != null && (allowFlatpak || spec.flatpakDeployment() == null)) return spec;
            }
        }
        return null;
    }

    private List<Path> desktopRoots() {
        List<Path> roots = new ArrayList<>();
        Path dataHome = absolutePath(environment.get("XDG_DATA_HOME"));
        roots.add(dataHome == null ? home.resolve(".local/share") : dataHome);
        String dataDirs = environment.get("XDG_DATA_DIRS");
        roots.addAll(pathList(dataDirs == null || dataDirs.isBlank() ? "/usr/local/share:/usr/share" : dataDirs, ":"));
        for (Path root : flatpakRoots) roots.add(root.resolve("exports/share"));
        return roots;
    }

    private LaunchSpec readDesktop(ExternalApp app, Path desktop) {
        Map<String, String> fields;
        try {
            if (!Files.isRegularFile(desktop) || Files.size(desktop) > 65536) return null;
            fields = desktopFields(Files.readAllLines(desktop));
        } catch (IOException ignored) {
            return null;
        }
        if (!"Application".equals(fields.get("Type")) || "true".equalsIgnoreCase(fields.get("Hidden"))) return null;
        String tryExec = fields.get("TryExec");
        if (tryExec != null && resolveExecutable(tryExec) == null) return null;

        List<String> exec = tokenize(fields.get("Exec"));
        if (exec.isEmpty()) return null;
        Path executable = resolveExecutable(exec.getFirst());
        if (executable == null) return null;
        Path flatpak = null;
        if ("flatpak".equals(executable.getFileName().toString())) {
            String id = fields.get("X-Flatpak");
            if (id == null) id = desktop.getFileName().toString().replaceFirst("\\.desktop$", "");
            if (!app.flatpakIds.contains(id) || !exec.contains("run") || !exec.contains(id)) return null;
            for (Path root : flatpakRoots) {
                Path deployment = root.resolve("app").resolve(id).resolve("current/active");
                if (Files.isDirectory(deployment)) {
                    flatpak = deployment;
                    break;
                }
            }
            if (flatpak == null) return null;
        }
        List<String> arguments = exec.subList(1, exec.size());
        if (arguments.stream().filter(FILE_CODES::contains).count() != 1
                || arguments.stream().anyMatch(arg -> arg.replace("%%", "").contains("%") && !FILE_CODES.contains(arg))) {
            return null;
        }
        Path workingDirectory = absolutePath(fields.get("Path"));
        if (workingDirectory != null && !Files.isDirectory(workingDirectory)) return null;
        Path icon = absolutePath(fields.get("Icon"));
        return new LaunchSpec(executable, arguments, workingDirectory == null ? executable.getParent() : workingDirectory,
                icon != null && Files.isRegularFile(icon) ? icon : null, flatpak);
    }

    private static Map<String, String> desktopFields(List<String> lines) {
        Map<String, String> fields = new HashMap<>();
        boolean main = false;
        for (String line : lines) {
            if (line.startsWith("[")) {
                if (main) break;
                main = line.equals("[Desktop Entry]");
            } else if (main) {
                int equals = line.indexOf('=');
                if (equals > 0) fields.put(line.substring(0, equals).strip(), line.substring(equals + 1).strip());
            }
        }
        return fields;
    }

    private static List<String> tokenize(String command) {
        if (command == null || command.isBlank()) return List.of();
        List<String> tokens = new ArrayList<>();
        var matcher = EXEC_TOKEN.matcher(command);
        int end = 0;
        while (matcher.find()) {
            if (matcher.start() != 0 && (matcher.start() == end || !command.substring(end, matcher.start()).isBlank())) {
                return List.of();
            }
            String token = matcher.group();
            if (token.startsWith("\"")) token = token.substring(1, token.length() - 1).replaceAll("\\\\([\\\\\"`$])", "$1");
            tokens.add(token);
            end = matcher.end();
        }
        return command.substring(end).isBlank() ? tokens : List.of();
    }

    private List<Path> standardLocations(ExternalApp app) {
        List<Path> candidates = new ArrayList<>();
        if (os.startsWith("Mac")) {
            String bundle = switch (app) {
                case BLENDER -> "Blender.app/Contents/MacOS/Blender";
                case SOLID_CRAFT -> "SolidCraft.app/Contents/MacOS/solidcraft";
                case BAMBU_STUDIO -> "BambuStudio.app/Contents/MacOS/BambuStudio";
            };
            candidates.add(Path.of("/Applications").resolve(bundle));
            candidates.add(home.resolve("Applications").resolve(bundle));
        } else if (os.startsWith("Windows")) {
            Set<Path> seen = new HashSet<>();
            for (String variable : List.of("ProgramW6432", "ProgramFiles", "ProgramFiles(x86)", "LOCALAPPDATA")) {
                Path root = absolutePath(environment.get(variable));
                if (root == null || !seen.add(root)) continue;
                if (variable.equals("LOCALAPPDATA")) root = root.resolve("Programs");
                switch (app) {
                    case BLENDER -> {
                        Path foundation = root.resolve("Blender Foundation");
                        candidates.add(foundation.resolve("Blender/blender.exe"));
                        if (!Files.isDirectory(foundation)) continue;
                        try (var versions = Files.list(foundation)) {
                            versions.filter(path -> path.getFileName().toString().startsWith("Blender "))
                                    .sorted(Comparator.reverseOrder())
                                    .map(path -> path.resolve("blender.exe"))
                                    .forEach(candidates::add);
                        } catch (IOException ignored) {
                            // Continue with the remaining standard locations.
                        }
                    }
                    case SOLID_CRAFT -> candidates.add(root.resolve("SolidCraft/solidcraft.exe"));
                    case BAMBU_STUDIO -> {
                        candidates.add(root.resolve("Bambu Studio/bambu-studio.exe"));
                        candidates.add(root.resolve("BambuStudio/bambu-studio.exe"));
                    }
                }
            }
        }
        return candidates;
    }

    private Path resolveExecutable(String command) {
        Path path = parsePath(command);
        if (path == null) return null;
        if (path.isAbsolute()) return isExecutable(path) ? path : null;
        if (path.getNameCount() != 1 || command.indexOf('/') >= 0 || command.indexOf('\\') >= 0) return null;
        for (Path directory : searchPath) {
            Path candidate = directory.resolve(path);
            if (isExecutable(candidate)) return candidate;
        }
        return null;
    }

    private static List<Path> pathList(String paths, String separator) {
        if (paths == null) return List.of();
        return Arrays.stream(paths.split(Pattern.quote(separator)))
                .map(ExternalAppLauncher::absolutePath).filter(path -> path != null).toList();
    }

    private static Path absolutePath(String value) {
        Path path = parsePath(value);
        return path != null && path.isAbsolute() ? path : null;
    }

    private static Path parsePath(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Path.of(value);
        } catch (InvalidPathException ignored) {
            return null;
        }
    }

    private static boolean isExecutable(Path path) {
        String name = path.getFileName() == null ? "" : path.getFileName().toString().toLowerCase(Locale.ROOT);
        return !name.endsWith(".bat") && !name.endsWith(".cmd") && !name.endsWith(".ps1")
                && !SHELLS.contains(name)
                && Files.isRegularFile(path) && Files.isExecutable(path);
    }

    record InstalledApp(ExternalApp app, Path original, LaunchSpec spec) {
        Path iconPath() {
            return spec.icon();
        }

        void open(Path source) throws IOException {
            List<String> command = command(source);
            try {
                new ProcessBuilder(command).directory(spec.workingDirectory().toFile())
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start().getOutputStream().close();
            } catch (IOException failure) {
                throw new IOException("Could not start " + app.label() + ".", failure);
            }
        }

        List<String> command(Path source) throws IOException {
            if (!source.isAbsolute() || !original.equals(source.normalize())
                    || !app.accepts(source) || !Files.isRegularFile(source)) {
                throw new IOException("The original file is no longer available for " + app.label() + ".");
            }
            if (!isExecutable(spec.executable()) || (spec.flatpakDeployment() != null
                    && !Files.isDirectory(spec.flatpakDeployment()))) {
                throw new IOException(app.label() + " is no longer available.");
            }
            List<String> command = new ArrayList<>();
            command.add(spec.executable().toString());
            if (app == ExternalApp.BLENDER && spec.flatpakDeployment() == null) {
                command.add("--disable-autoexec");
                command.add(original.toString());
                return command;
            }
            for (String argument : spec.arguments()) {
                if (app == ExternalApp.BLENDER && (argument.equals("@@") || argument.equals("@@u"))
                        && !command.contains("--disable-autoexec")) {
                    command.add("--disable-autoexec");
                }
                if (!FILE_CODES.contains(argument)) {
                    command.add(argument.replace("%%", "%"));
                    continue;
                }
                if (app == ExternalApp.BLENDER && !command.contains("--disable-autoexec")) {
                    command.add("--disable-autoexec");
                }
                command.add(argument.equals("%u") || argument.equals("%U")
                        ? original.toUri().toASCIIString() : original.toString());
            }
            if (spec.arguments().isEmpty()) command.add(original.toString());
            return command;
        }
    }

    private record LaunchSpec(Path executable, List<String> arguments, Path workingDirectory, Path icon, Path flatpakDeployment) {
        static LaunchSpec direct(Path executable) {
            return new LaunchSpec(executable, List.of(), executable.getParent(), null, null);
        }
    }
}

package tools.vitruv.neojoin.ide;

import com.google.inject.Guice;
import com.google.inject.util.Modules;
import org.eclipse.emf.ecore.impl.EPackageRegistryImpl;
import org.eclipse.lsp4j.MessageParams;
import org.eclipse.lsp4j.MessageType;
import org.eclipse.lsp4j.jsonrpc.Launcher;
import org.eclipse.lsp4j.services.LanguageClient;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.ide.server.ServerLauncher;
import org.eclipse.xtext.ide.server.ServerModule;
import org.eclipse.xtext.util.IFileSystemScanner;
import org.jspecify.annotations.NullUnmarked;
import org.jspecify.annotations.Nullable;
import picocli.CommandLine;
import picocli.CommandLine.ArgGroup;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import tools.vitruv.neojoin.collector.PackageModelCollector;

import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;

@NullUnmarked
@Command(name = "NeoJoin IDE", mixinStandardHelpOptions = true)
public class Main implements Runnable {

    @Option(
            names = {"-m", "--meta-model-path"},
            paramLabel = "MODEL-PATH",
            required = true,
            description = "Path specification to find referenced meta-models."
    )
    String metaModelPath;

    @Option(
            names = {"--excluded-directories"},
            paramLabel = "NAMES",
            split = ";",
            description = "Names of directories that are not indexed (e.g. build output), separated by semicolons."
    )
    List<String> excludedDirectories = new ArrayList<>();

    @ArgGroup(exclusive = false)
    Logging logging;

    static class Logging {

        @Option(
                names = {"--log"},
                paramLabel = "LOG-FILE",
                required = true,
                arity = "0..1",
                fallbackValue = "neojoin-ide-debug.log",
                description = "Enable logging."
        )
        Path logFile;

        @Option(
                names = {"--trace"},
                description = "Enable trace logging for the language server (requires logging enabled)."
        )
        boolean trace;

    }

    // language clients that start the server themselves (for example vscode-languageclient) append --stdio, so the
    // option must not be an error
    @SuppressWarnings("unused")
    @Option(names = {"--stdio"}, description = "Use stdio for communication (default, has no effect).")
    boolean stdio;

    @Override
    public void run() {
        runHeadless();
        terminateChildProcessesOnExit();
        var ioConfig = redirectIo();

        List<MessageParams> messages = new ArrayList<>();
        try {
            var collectionResult = new PackageModelCollector(metaModelPath).collect();
            NeoJoinIdeSetup.Registry = collectionResult.right();

            collectionResult.left().forEach(issue ->
                messages.add(new MessageParams(
                    issue.severity() == Severity.ERROR ? MessageType.Error : MessageType.Warning,
                    issue.toString()
                ))
            );
        } catch (Exception ex) {
            // the collector reports problems of the models as issues, so this is an internal error
            NeoJoinIdeSetup.Registry = new EPackageRegistryImpl();
            var errorMessage = "Failed to load the meta-models: " + ex;
            messages.add(new MessageParams(MessageType.Error, errorMessage));
            System.err.printf("[ERROR] %s%n  > full meta-model path: %s%n", errorMessage, metaModelPath);
        }

        System.out.println("Starting NeoJoin IDE server...");

        var serverModule = Modules.override(new ServerModule()).with(binder ->
            binder.bind(IFileSystemScanner.class)
                .toInstance(new NeoJoinFileSystemScanner(Set.copyOf(excludedDirectories)))
        );
        var languageServer = Guice.createInjector(serverModule).getInstance(NeoJoinIdeServer.class);
        var launcher = Launcher.createLauncher(
            languageServer, LanguageClient.class,
            ioConfig.in(), ioConfig.out(),
            true, ioConfig.trace()
        );

        showMessages(launcher, messages);

        languageServer.connect(launcher.getRemoteProxy());
        var future = launcher.startListening();

        System.out.println("NeoJoin IDE server started.");

        try {
            future.get(); // wait until the language server is stopped
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * PlantUML uses AWT to render the visualization (also for SVG, for example to measure text). Without headless mode,
     * AWT initializes the GUI toolkit of the platform, which turns the server process into a GUI application (for
     * example, it connects to the display server or appears in the macOS Dock). The server never opens a window. The
     * property must be set before AWT is first used.
     */
    private static void runHeadless() {
        System.setProperty("java.awt.headless", "true");
    }

    /**
     * The visualization starts Graphviz processes through PlantUML. They can outlive their request (PlantUML does not
     * stop them when the rendering times out) and would keep running after the server exits. A shutdown hook runs when
     * the server exits normally, for example after the exit notification or when the client closes the connection, but
     * not when the process is killed.
     */
    private static void terminateChildProcessesOnExit() {
        Runtime.getRuntime().addShutdownHook(new Thread(() ->
            ProcessHandle.current().descendants().forEach(ProcessHandle::destroyForcibly)
        ));
    }

    private void showMessages(Launcher<LanguageClient> launcher, Iterable<MessageParams> messages) {
        for (var message : messages) {
            launcher.getRemoteProxy().showMessage(message);
        }
    }

    private record LanguageServerIoConfig(
        InputStream in,
        OutputStream out,
        @Nullable PrintWriter trace
    ) {
    }

    /**
     * Redirect standard IO because stdin and stdout are used for LSP communication.
     */
    private LanguageServerIoConfig redirectIo() {
        var logStream = getLogOutputStream();

        final var config = new LanguageServerIoConfig(
            System.in,
            System.out,
            logStream != null && isTraceLoggingEnabled()
                ? new PrintWriter(logStream, true, StandardCharsets.UTF_8)
                : null
        );

        System.setIn(ServerLauncher.silentIn());
        System.setOut(new PrintStream(
            logStream != null ? logStream : ServerLauncher.silentOut(),
            true,
            StandardCharsets.UTF_8
        ));
        if (logStream != null) {
            // if there is a log file, also redirect stderr to keep all output in one place
            System.setErr(System.out);
        }

        return config;
    }

    private boolean isTraceLoggingEnabled() {
        return logging != null && logging.trace;
    }

    private @Nullable OutputStream getLogOutputStream() {
        if (logging == null) {
            return null;
        }

        try {
            return new FileOutputStream(logging.logFile.toFile());
        } catch (FileNotFoundException e) {
            throw new RuntimeException(
                "Failed to open log file (%s): %s%n".formatted(
                    logging.logFile.toAbsolutePath().normalize(),
                    e.getMessage()
                )
            );
        }
    }

    public static void main(String[] args) {
        System.exit(new CommandLine(new Main()).execute(args));
    }
}

package tools.vitruv.neojoin.frontend.cli;

import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.common.util.WrappedException;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.util.Diagnostician;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.Issue;
import org.jspecify.annotations.NullUnmarked;
import org.jspecify.annotations.Nullable;

import picocli.CommandLine;
import picocli.CommandLine.ArgGroup;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import tools.vitruv.neojoin.NeoJoinStandaloneSetup;
import tools.vitruv.neojoin.Parser;
import tools.vitruv.neojoin.SourceLocation;
import tools.vitruv.neojoin.Parser.QueryParserIssue;
import tools.vitruv.neojoin.collector.CollectorIssue;
import tools.vitruv.neojoin.collector.InstanceModelCollector;
import tools.vitruv.neojoin.collector.PackageDuplicationException;
import tools.vitruv.neojoin.collector.PackageModelCollector;
import tools.vitruv.neojoin.generation.MetaModelGenerator;
import tools.vitruv.neojoin.transformation.emf.Transformator;
import tools.vitruv.neojoin.transformation.emf.TransformatorException;
import tools.vitruv.neojoin.common.EMFUtils;
import tools.vitruv.neojoin.common.Utils;

import java.util.Optional;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

@NullUnmarked
@Command(
    name = "neojoin",
    version = "NeoJoin CLI 1.0.0",
    mixinStandardHelpOptions = true,
    footer = {
        "",
        "Model Path",
        "  A semicolon separated list of paths to search for models",
        "  used in the options --meta-model-path and --instance-model-path.",
        "  Examples:",
        "  - Linux: /path/to/directory;/path/to/file.ecore",
        "  - Windows: C:\\path\\to\\directory;C:/path/to/file.ecore",
    })
public class Main implements Callable<Integer> {

    private static final String SEVERITY_LINE_FORMAT = "[%s] %s%n";

    @Parameters(index = "0", paramLabel = "QUERY", description = "Path to the query file.")
    Path queryFile;

    @Option(names = {"-m", "--meta-model-path"}, paramLabel = "MODEL-PATH", required = true,
            description = "Model path (see below) to find referenced meta-models (.ecore).")
    String metaModelPath;

    @ArgGroup(exclusive = false, heading = "Generate the meta-model:%n")
    @Nullable
    Generate generate;

    static class Generate {

        @Option(names = {"-g", "--generate"}, paramLabel = "OUTPUT", required = true,
                description = "Generate the meta-model and write it to the given output file or directory.")
        Path output;

    }


    @ArgGroup(exclusive = false, heading = "Transform the input models:%n")
    @Nullable
    Transform transform;

    static class Transform {

        @Option(names = {"-i", "--instance-model-path"}, paramLabel = "MODEL-PATH", required = true,
                description = "Model path (see below) to find instance models (.xmi).")
        String instanceModelPath;

        @Option(names = {"-t", "--transform"}, paramLabel = "OUTPUT", required = true,
                description = "Transform the input models based on the query and write the result to the given "
                              + "output file or directory.")
        Path output;

        @Option(names = {"-p", "--parameters"}, paramLabel = "PARAMS", split = ",", required = false,
                description = "Query parameters as comma-separated name=value pairs. "
                              + "Supported Scalar Types: EString, EInt, EDouble, EBoolean, ELong and EFloat. "
                              + "Strings with spaces have to be quoted. "
                              + "For EClass/EList parameters the value is a path to an XMI file. "
                              + "Example: -p featureName=Navigation,activeFeatures=config.xmi")
        Map<String, String> parameters;

    }

    /**
     * CLI entry point.
     *
     * @return exit code
     */
    @Override
    public Integer call() {
        try {
            return execute();
        } catch (ParameterResolutionException | PackageDuplicationException e) {
            printError(e.getMessage());
        } catch (IllegalArgumentException ex) {
            System.out.println("illegal argument exception");
            printError("%s", ex.getMessage());
        } catch (TransformatorException e) {
            var source = e.getSourceElement();
            if (source != null) {
                printError("%s (%s)", e.getMessage(), SourceLocation.from(source).display());
            } else {
                printError(e.getMessage());
            }
        } catch (IOException e) {
            printError("Failed to write output: %s", e.getMessage());
        } catch (WrappedException e) {
            e.printStackTrace();
            printError("Failed to read input model: %s", e.getMessage());
        }

        return 1;
    }

    /**
     * Prints an error message with optional formatting arguments.
     *
     * @param message message format string
     * @param args    formatting arguments
     * @see java.io.PrintStream#printf(String, Object...)
     */
    private static void printError(String message, @Nullable Object... args) {
        System.err.print("[ERROR] ");
        System.err.printf(message, args);
        System.err.println();
    }

    /**
     * Execute the CLI operation.
     *
     * @return exit code
     */
    private int execute()
            throws IOException, ParameterResolutionException, PackageDuplicationException, TransformatorException {
        // collect available meta-models
        var collectionResult = new PackageModelCollector(metaModelPath).collect();
        printCollectorIssues(collectionResult.left());
        EPackage.Registry registry = collectionResult.right();

        // parse query
        var setup = new NeoJoinStandaloneSetup(registry);
        var result = setup.getParser().parse(URI.createFileURI(queryFile.toString()));

        printIssues(result.issue());

        if (result instanceof Parser.Result.Failure) {
            return 1;
        }

        if (generate == null && transform == null) {
            // neither generation nor transformation requested
            System.out.println("Query is valid. Use --generate or --transform for further processing.");
            return 0;
        }

        var aqr = ((Parser.Result.Success) result).aqr();

        // generate meta-model
        var targetMetaModel = new MetaModelGenerator(aqr).generate();
        printIssues(targetMetaModel.diagnostic());
        if (generate != null) {
            EMFUtils.save(getOutputURI(generate.output, "ecore"), targetMetaModel.pack());
        }

        if (transform != null) {
            // transform instance models
            var instanceCollectionResult = new InstanceModelCollector(transform.instanceModelPath, registry).collect();
            printCollectorIssues(instanceCollectionResult.left());
            if (instanceCollectionResult.left().stream().anyMatch(issue -> issue.severity() == Severity.ERROR)) {
                return 1;
            }
            var inputModels = instanceCollectionResult.right();
            Map<String, Object> paramValues = ParameterResolver.resolve(
                aqr.parameters(),
                transform.parameters != null ? transform.parameters : Map.of(),
                registry
            );

            var targetInstanceModel = new Transformator(
                setup.getExpressionHelper(),
                aqr,
                targetMetaModel.pack(),
                inputModels,
                paramValues
            ).transform();
            EMFUtils.save(getOutputURI(transform.output, "xmi"), targetInstanceModel);
            validateInstanceModel(targetInstanceModel);
        }

        return 0;
    }

    private static void printIssues(Optional<? extends QueryParserIssue> issue) {
        issue.ifPresent(it -> {
            switch (it) {
                case QueryParserIssue.ValidationIssue(var validationIssues) -> printIssues(validationIssues);
                case QueryParserIssue.ReadingQueryFailed readingQueryFailed ->
                    printError(readingQueryFailed.toString());
                case QueryParserIssue.InvalidFileExtention invalidFileExtention ->
                    printError(invalidFileExtention.toString());
            }
        });
    }

    private static void printIssues(List<Issue> issues) {
        for (Issue issue : issues) {
            System.err.printf(
                "[%s] %s (%s)%n",
                issue.getSeverity().name(),
                issue.getMessage(),
                SourceLocation.from(issue).display()
            );
        }
    }

    private static void printIssues(Diagnostic rootDiagnostic) {
        if (rootDiagnostic.getSeverity() == Diagnostic.OK) {
            return;
        }

        rootDiagnostic.getChildren().forEach(d ->
            System.err.printf(SEVERITY_LINE_FORMAT, EMFUtils.diagnosticSeverityText(d), d.getMessage())
        );
    }

    private static void printCollectorIssues(List<CollectorIssue> issues) {
        for (var issue : issues) {
            System.err.printf(SEVERITY_LINE_FORMAT, issue.severity().name(), issue);
        }
    }

    /**
     * Infer the output file URI based on the given output path and file extension.
     *
     * @param output    the output path (file or directory)
     * @param extension file extension of the output file
     * @return the output file URI
     */
    private URI getOutputURI(Path output, String extension) {
        if (Files.isDirectory(output)) { // if output is given as directory, infer file name from input file
            String outputFileName = Utils.removeSuffix(queryFile.getFileName().toString(), ".nj") + "." + extension;
            output = output.resolve(outputFileName);
        }

        return URI.createFileURI(output.toString());
    }

    /**
     * Validate the given instance model and print any validation issues.
     *
     * @param instanceModel the instance model to validate
     */
    private void validateInstanceModel(EObject instanceModel) {
        var rootDiagnostic = Diagnostician.INSTANCE.validate(instanceModel);
        if (rootDiagnostic.getSeverity() == Diagnostic.OK) {
            return;
        }

        System.err.println("[WARNING] Generated instance model failed validation:");
        for (var diagnostic : rootDiagnostic.getChildren()) {
            if (diagnostic.getSeverity() != Diagnostic.OK) {
                System.err.printf(SEVERITY_LINE_FORMAT, getSeverityString(diagnostic), diagnostic.getMessage());
            }
        }
    }

    private String getSeverityString(Diagnostic diagnostic) {
        return switch (diagnostic.getSeverity()) {
            case Diagnostic.OK -> "OK";
            case Diagnostic.INFO -> "INFO";
            case Diagnostic.WARNING -> "WARNING";
            case Diagnostic.ERROR -> "ERROR";
            default -> "UNKNOWN";
        };
    }

    public static void main(String[] args) {
        System.exit(new CommandLine(new Main()).execute(args));
    }

}

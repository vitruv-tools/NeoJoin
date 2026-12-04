package tools.vitruv.neojoin;

import com.google.inject.Inject;
import com.google.inject.name.Named;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.common.util.WrappedException;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.xtext.Constants;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.util.CancelIndicator;
import org.eclipse.xtext.validation.CheckMode;
import org.eclipse.xtext.validation.IResourceValidator;
import org.eclipse.xtext.validation.Issue;

import tools.vitruv.neojoin.Parser.QueryParserIssue.ValidationIssue;
import tools.vitruv.neojoin.aqr.AQRBuilder;
import tools.vitruv.neojoin.ast.ViewTypeDefinition;
import tools.vitruv.neojoin.jvmmodel.ExpressionHelper;
import tools.vitruv.neojoin.model.AQR;

import java.util.List;
import java.util.Optional;

/**
 * Small wrapper class for parsing a given file, validating it and building the corresponding {@link AQR}.
 *
 * @see #parse(URI)
 */
public class Parser {

    public sealed interface Result {

        public Optional<? extends QueryParserIssue> issue();

        record Success(
            AQR aqr,
            Optional<QueryParserIssue.ValidationIssue> issue
        ) implements Result {

            Success(AQR aqr, List<Issue> issues) {
                this(aqr, issues.isEmpty() ? Optional.empty() : Optional.of(new ValidationIssue(issues)));
            }
        }

        record Failure(QueryParserIssue cause) implements Result {

            @Override
            public Optional<QueryParserIssue> issue() {
                return Optional.of(cause());
            }
        }

    }

    public sealed interface QueryParserIssue {
        public record ValidationIssue(List<Issue> issues) implements QueryParserIssue {}

        public record InvalidFileExtention(URI file, String expectedExtension) implements QueryParserIssue {

            @Override
            public String toString() {
                return "Cannot parse given file: unknown file extension (expected: %s, actual: %s)".formatted(
                    expectedExtension,
                    file.fileExtension()
                );
            }
        }

        public record ReadingQueryFailed(Exception cause) implements QueryParserIssue {

            @Override
            public String toString() {
                return "Failed to read query: %s".formatted(cause.getMessage());
            }
        }
    }

    private final ResourceSet resourceSet = new ResourceSetImpl();

    @Inject
    private IResourceValidator validator;

    @Inject
    @Named(Constants.FILE_EXTENSIONS)
    private String fileExtension;

    @Inject
    private ExpressionHelper expressionHelper;

    public Result parse(URI file) {
        if (!file.fileExtension().equals(fileExtension)) {
            return new Result.Failure(new QueryParserIssue.InvalidFileExtention(file, fileExtension));
        }

        // load file + parse
        Resource resource;
        try {
            resource = resourceSet.getResource(file, true);
        } catch (WrappedException e) {
            return new Result.Failure(new QueryParserIssue.ReadingQueryFailed(e));
        }

        return parse(resource);
    }

    public Result parse(Resource resource) {
        // resolve lazy references (proxies) and validate parser result
        var issues = validator.validate(resource, CheckMode.ALL, CancelIndicator.NullImpl);
        var hasError = issues.stream().anyMatch(issue -> issue.getSeverity() == Severity.ERROR);
        if (hasError) {
            return new Result.Failure(new QueryParserIssue.ValidationIssue(issues));
        }

        if (resource.getContents().isEmpty()) {
            return new Result.Failure(new QueryParserIssue.ValidationIssue(List.of()));
        }

        var aqr = new AQRBuilder((ViewTypeDefinition) resource.getContents().getFirst(), expressionHelper).build();
        return new Result.Success(aqr, issues);
    }
}

package ontey.ccmd.command.requirement;

import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.*;
import lombok.experimental.Accessors;
import ontey.api.javascript.Javascript;
import ontey.ccmd.command.context.ParseContext;
import ontey.ccmd.util.JavascriptUtil;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

@RequiredArgsConstructor
@Getter
@Accessors(fluent = true)
@EqualsAndHashCode
@ToString
public final class JavascriptReferenceRequirement implements Requirement {
	
	private final @NonNull String javascriptFilePath;
	
	@EqualsAndHashCode.Exclude
	@ToString.Exclude
	private final Javascript javascriptExecutor = JavascriptUtil.createPlainJavascript();
	
	@Override
	public @NonNull Predicate<CommandSourceStack> parseRequirement(@NonNull ParseContext context) {
		var javascript = JavascriptUtil.getFileContents(context, javascriptFilePath);
		
		return RequirementJavascriptUtil.parseJavascript(javascriptExecutor, javascript, context);
	}
	
	@Override
	public @NotNull Map<String, Object> serialize() {
		return Map.of(
		  "type", "javascript_reference",
		  "javascript-file", javascriptFilePath
		);
	}
}

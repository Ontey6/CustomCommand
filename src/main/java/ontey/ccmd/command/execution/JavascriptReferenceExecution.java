package ontey.ccmd.command.execution;

import com.mojang.brigadier.Command;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.*;
import lombok.experimental.Accessors;
import ontey.api.javascript.Javascript;
import ontey.ccmd.command.context.ParseContext;
import ontey.ccmd.util.JavascriptUtil;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.Objects;

@RequiredArgsConstructor
@Getter
@Accessors(fluent = true)
@EqualsAndHashCode
@ToString
public final class JavascriptReferenceExecution implements Execution {
	
	private final @NonNull String javascriptFile;
	
	@EqualsAndHashCode.Exclude
	@ToString.Exclude
	private final Javascript javascriptExecutor = JavascriptUtil.createPlainJavascript();
	
	@Override
	public @NonNull Command<CommandSourceStack> parseExecution(@NonNull ParseContext context) {
		String javascript = JavascriptUtil.getFileContents(context, javascriptFile);
		
		return ExecutionJavascriptUtil.parseJavascript(javascriptExecutor, javascript, context);
	}
	
	@Override
	public @NotNull Map<String, Object> serialize() {
		return Map.of(
		  "type", "javascript_reference",
		  "javascript-file", javascriptFile
		);
	}
}

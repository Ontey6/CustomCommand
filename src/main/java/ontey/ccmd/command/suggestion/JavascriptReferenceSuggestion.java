package ontey.ccmd.command.suggestion;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.*;
import lombok.experimental.Accessors;
import ontey.api.javascript.Javascript;
import ontey.ccmd.command.context.ParseContext;
import ontey.ccmd.command.suggestion.entry.SuggestionEntry;
import ontey.ccmd.util.JavascriptUtil;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import static ontey.ccmd.command.suggestion.Util.parseJavascript;

@RequiredArgsConstructor
@Getter
@Accessors(fluent = true)
@EqualsAndHashCode
@ToString
public final class JavascriptReferenceSuggestion implements Suggestion {
	
	private final String javascriptFile;
	
	@EqualsAndHashCode.Exclude
	@ToString.Exclude
	private final Javascript javascriptExecutor = JavascriptUtil.createPlainJavascript();
	
	@Override
	public @NonNull List<? extends @NonNull SuggestionEntry> parseSuggestionList(@NonNull ParseContext context, @NonNull CommandContext<CommandSourceStack> commandContext, @NonNull SuggestionsBuilder suggestionsBuilder) {
		var javascript = JavascriptUtil.getFileContents(context, javascriptFile);
		return parseJavascript(javascriptExecutor, javascript, context, commandContext, suggestionsBuilder);
	}
	
	@Override
	public @NotNull Map<String, Object> serialize() {
		return Map.of(
		  "type", "javascript_reference",
		  "javascript-file", javascriptFile
		);
	}
}

package ontey.ccmd.command.suggestion;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.*;
import lombok.experimental.Accessors;
import ontey.api.javascript.JavaScriptException;
import ontey.api.javascript.Javascript;
import ontey.ccmd.command.context.ParseContext;
import ontey.ccmd.command.suggestion.entry.SuggestionEntry;
import ontey.ccmd.util.JavascriptUtil;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import static ontey.ccmd.command.suggestion.Util.parseJavascript;
import static ontey.ccmd.util.JavascriptUtil.*;

@RequiredArgsConstructor
@Getter
@Accessors(fluent = true)
@EqualsAndHashCode
@ToString
public final class JavascriptSuggestion implements Suggestion {
	
	private final String javascript;
	
	@EqualsAndHashCode.Exclude
	@ToString.Exclude
	private final Javascript javascriptExecutor = JavascriptUtil.createPlainJavascript();
	
	@Override
	public @NonNull List<? extends @NonNull SuggestionEntry> parseSuggestionList(@NonNull ParseContext context, @NonNull CommandContext<CommandSourceStack> commandContext, @NonNull SuggestionsBuilder suggestionsBuilder) {
		return parseJavascript(javascriptExecutor, javascript, context, commandContext, suggestionsBuilder);
	}
	
	@Override
	public @NotNull Map<String, Object> serialize() {
		return Map.of(
		  "type", "javascript",
		  "javascript", javascript
		);
	}
}

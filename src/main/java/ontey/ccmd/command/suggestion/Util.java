package ontey.ccmd.command.suggestion;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.NonNull;
import ontey.api.javascript.JavaScriptException;
import ontey.api.javascript.Javascript;
import ontey.ccmd.command.context.ParseContext;
import ontey.ccmd.command.suggestion.entry.SuggestionEntry;

import java.util.List;
import java.util.function.Function;

import static ontey.ccmd.util.JavascriptUtil.*;

class Util {
	
	public static @NonNull List<SuggestionEntry> parseJavascript(Javascript javascript, String code, @NonNull ParseContext context, @NonNull CommandContext<CommandSourceStack> commandContext, @NonNull SuggestionsBuilder suggestionsBuilder) {
		addBaseToJavascript(javascript);
		addContextToJavascript(commandContext, javascript);
		addSuggestionsToJavascript(suggestionsBuilder, javascript);
		
		try {
			var function = (Function<Object[], Object>) javascript.eval(code);
			
			if(function == null)
				throw context.newException("The javascript doesn't return anything (Should return an arrow function returning a list like '() => [1, 2, 3, \"Hello World\"]')");
			
			var list = (List<?>) function.apply(new Object[0]);
			
			return list.stream().map(suggestion -> {
				var entry = suggestion instanceof SuggestionEntry entry1 ? entry1 : SuggestionEntry.deserialize(suggestion);
				
				if(entry == null)
					throw context.newException("An entry in the javascript suggestions is invalid");
				
				return entry;
			}).toList();
		} catch(JavaScriptException e) {
			throw context.newException("A javascript error occurred.", e);
		} catch(ClassCastException e) {
			throw context.newException("The javascript doesn't return the right type (It should be an arrow function returning a list like '() => [1, 2, 3, \"Hello World\"]')", e);
		}
	}
}

package ontey.ccmd.command.parser;

import lombok.NonNull;
import ontey.api.config.ConfigSection;
import ontey.ccmd.command.CommandSection;
import ontey.ccmd.command.CustomCommand;
import ontey.ccmd.command.component.CommandComponents;
import ontey.ccmd.command.component.LiteralCommandComponent;
import ontey.ccmd.command.config.CustomCommandConfig;
import ontey.ccmd.command.context.ParseContext;
import org.intellij.lang.annotations.MagicConstant;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class CustomCommandParser {
	
	/// Parses a [CustomCommand] from the given section.
	///
	/// @param baseSection The command's section
	
	@NonNull
	public static CustomCommand parseYaml(@NonNull ConfigSection baseSection, @NonNull File file) {
		var context = new ParseContext(baseSection.getName(), true);
		var values = CustomCommandConfig.deserialize(context, baseSection, 0);
		var commandComponent = (LiteralCommandComponent) CommandComponents.parseCommandComponent(context, baseSection);
		CustomCommand command = new CustomCommand(values, commandComponent, file);
		
		var children = parseChildren(context, baseSection, command);
		
		for(var child : children)
			command.addChild(child);
		
		command.freeze();
		
		return command;
	}
	
	private static CommandSection parseCommandSection(@NonNull ParseContext baseContext, @NonNull ConfigSection baseSection, @NonNull CommandSection parent) {
		var basePrefixLength = getPrefixLength(baseSection.getName());
		var baseValues = CustomCommandConfig.deserialize(baseContext, baseSection, basePrefixLength);
		var baseComponent = CommandComponents.parseCommandComponent(baseContext, baseSection);
		var base = new CommandSection(parent.root(), parent, baseValues, baseComponent);
		
		for(var key : baseSection.getKeys(false)) {
			if(!baseSection.isSection(key))
				continue;
			
			int childPrefixLength = getPrefixLength(key);
			
			if(childPrefixLength == -1)
				continue;
			
			var childContext = baseContext.withArgumentName(key.substring(childPrefixLength));
			var childSection = baseSection.getSection(key);
			
			assert childSection != null;
			
			var childValues = CustomCommandConfig.deserialize(childContext, childSection, childPrefixLength);
			
			if(!childValues.enabled())
				continue;
			
			var childComponent = CommandComponents.parseCommandComponent(childContext, childSection);
			var child = new CommandSection(parent.root(), base, childValues, childComponent);
			var childChildren = parseChildren(childContext, childSection, child);
			
			for(var childChild : childChildren)
				child.addChild(childChild);
			
			base.addChild(child);
		}
		
		base.freeze();
		
		return base;
	}
	
	private static List<CommandSection> parseChildren(ParseContext context, ConfigSection baseSection, @NonNull CommandSection parent) {
		List<CommandSection> out = new ArrayList<>();
		
		for(var key : baseSection.getKeys(false)) {
			if(!baseSection.isSection(key))
				continue;
			
			int prefixLength = getPrefixLength(key);
			
			if(prefixLength == -1)
				continue;
			
			var childContext = context.withArgumentName(key.substring(prefixLength));
			var childSection = baseSection.getSection(key);
			
			assert childSection != null;
			
			if(!childSection.getBoolean("enabled", true))
				continue;
			
			out.add(parseCommandSection(childContext, childSection, parent));
		}
		
		return out;
	}
	
	@MagicConstant(intValues = {8, 9, -1})
	private static int getPrefixLength(String key) {
		if(key.startsWith("literal:"))
			return 8;
		else if(key.startsWith("argument:"))
			return 9;
		else
			return -1;
	}
}

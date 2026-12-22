package ontey.ccmd.plugincommand;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.NonNull;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import ontey.api.command.argument.Arg;
import ontey.ccmd.command.CommandSection;
import ontey.ccmd.command.CustomCommand;
import ontey.ccmd.command.registry.CustomCommandRegistry;
import ontey.ccmd.updater.Update;
import ontey.ccmd.updater.Updater;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import static net.kyori.adventure.text.format.NamedTextColor.*;
import static ontey.api.command.Command.SUCCESS;

class Util {
	
	private Util() {
	
	}
	
	@SuppressWarnings("FieldCanBeLocal")
	public static final String PERMISSION = "ccmd.command.custom-command";
	
	public static void sendConditional(CommandSender sender, List<String> selected, String key, Object value, String description) {
		if(selected.isEmpty() || selected.contains(key))
			sender.sendMessage(keyValue(key, value, description));
	}
	
	public static Component keyValue(String key, Object value, String description) {
		return Component
		  .text("> ")
		  .append(Component.text(key)
			 .hoverEvent(HoverEvent.showText(Component.text(description))))
		  .append(Component.text(": "))
		  .append(Component.text(String.valueOf(value), YELLOW));
	}
	
	public static boolean hasNodePermission(CommandSourceStack source, String identifier) {
		return source.getSender().hasPermission(PERMISSION + "." + identifier);
	}
	
	public static void addHelpNodes(LiteralArgumentBuilder<CommandSourceStack> base, List<? extends CommandSection> list) {
		for(var section : list) {
			if(!section.enabled())
				continue;
			
			var permission = section.permissionOrDefault();
			var child = Arg.literal(section.name())
			  .requires(source -> permission == null || source.getSender().hasPermission(permission))
			  .executes(ctx -> {
				  var sender = ctx.getSource().getSender();
				  var description = section.description();
				  
				  if(description != null)
					  sender.sendMessage(Component.text(section.name()).append(Component.text(": ")).append(Component.text(description, YELLOW)));
				  else
					  sender.sendMessage(Component.text("This " + (section instanceof CustomCommand ? "command" : "command section") + " doesn't specify a description", RED));
				  
				  return SUCCESS;
			  });
			
			if(!section.children().isEmpty())
				addHelpNodes(child, section.children());
			
			base.then(child);
		}
	}
	
	@NonNull
	public static Update requireUpdate() throws CommandSyntaxException {
		var latest = Updater.getLatest();
		
		if(latest == null)
			throw Arg.simpleException("[CustomCommand] Already on the latest version!");
		
		return latest;
	}
	
	public static String cutCooldownlessPrefix(String input) {
		var index = input.indexOf(' ');
		input = input.substring(index + 1);
		
		return input.substring("cooldownless run ".length());
	}
	
	public static <T extends Enum<T>> List<LiteralArgumentBuilder<CommandSourceStack>> createEnumLiterals(Enum<T>[] values, BiConsumer<Enum<T>, LiteralArgumentBuilder<CommandSourceStack>> modifier) {
		List<LiteralArgumentBuilder<CommandSourceStack>> out = new ArrayList<>(values.length);
		
		for(var value : values) {
			var literal = Arg.literal(value.name());
			modifier.accept(value, literal);
			out.add(literal);
		}
		
		return out;
	}
	
	public static <T extends Enum<T>> void thenEnumLiterals(LiteralArgumentBuilder<CommandSourceStack> base, Enum<T>[] values, BiConsumer<Enum<T>, LiteralArgumentBuilder<CommandSourceStack>> modifier) {
		for(var literal : createEnumLiterals(values, modifier))
			base.then(literal);
	}
	
	public static void addCooldownsRecursively(CommandSection section, Map<CustomCommand, List<CommandSection>> map) {
		var cooldown = section.cooldown();
		var root = section.root();
		
		if(cooldown.isZero())
			return;
		
		map.compute(root, (_, sections) -> {
			if(sections == null)
				return new ArrayList<>(List.of(section));
			
			sections.add(section);
			return sections;
		});
		
		
	}
	
	public static final List<Character> LIST_PREFIXES = List.of('•', '◦', '▪', '‣', '⦿', '▫');
	
	public static final int INDENT = 2;
	
	public static void sendCooldownRecursively(CommandSender sender, CommandSection section, int index) {
		if(index == 0)
			sender.sendMessage(Component.text(section.name(), YELLOW)
			  .append(Component.text(':', GRAY))
			  .append(section));
	}
	
	public static Map<CustomCommand, List<CommandSection>> getCooldowns() {
		var commands = CustomCommandRegistry.getLoadedCommands();
		Map<CustomCommand, List<CommandSection>> map = new HashMap<>(commands.size());
		
		for(var command : commands)
			addCooldownsRecursively(command, map);
		
		return map;
	}
}

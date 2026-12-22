package ontey.ccmd.plugincommand;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import fyi.pauli.opentoast.TutorialToast;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.argument.resolvers.PlayerProfileListResolver;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import ontey.api.command.Command;
import ontey.api.command.argument.Arg;
import ontey.api.loader.AutoRegistered;
import ontey.ccmd.command.CommandSection;
import ontey.ccmd.command.data.CommandData;
import ontey.ccmd.command.registry.CustomCommandRegistry;
import ontey.ccmd.cooldown.execution.CooldownlessExecutionTime;
import ontey.ccmd.cooldown.owner.CooldownOwner;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static com.mojang.brigadier.exceptions.CommandSyntaxException.BUILT_IN_EXCEPTIONS;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static ontey.ccmd.Main.plugin;
import static ontey.ccmd.plugincommand.Util.*;
import static ontey.ccmd.shared.SharedConstants.*;

@AutoRegistered
public class CustomCommandCommand extends Command {
	
	private final List<String> subPermissions = List.of(
	  "update",
	  "commands",
	  "command",
	  "help",
	  "reload",
	  "unload",
	  "load",
	  "cooldowns",
	  "cooldownless",
	  "version",
	  "feature"
	);
	
	public CustomCommandCommand() {
		super("custom-command");
		
		//permission = "ccmd.command.custom-command";
		description = "The main command of the CustomCommand plugin by Ontey";
		aliases.add("ccmd");
		
		root
		  .requires(source -> source.getSender().hasPermission("ccmd.command.custom-command") || subPermissions.stream().anyMatch(node -> hasNodePermission(source, node)))
		  .executes(versionExecution())
		  .then(update()
			 .then(updateDownload())
			 .then(updateInfo()))
		  .then(commands()
			 .then(commandsWith()))
		  .then(command())
		  .then(help())
		  .then(reload())
		  .then(load())
		  .then(unload())
		  .then(version())
		  .then(cooldowns())
		  .then(cooldownless())
		  .then(feature()
		    .then(toast()))
		;
	}
	
	private com.mojang.brigadier.Command<CommandSourceStack> versionExecution() {
		return ctx -> {
			if(!hasNodePermission(ctx.getSource(), "version")) {
				var reader = new StringReader(ctx.getInput());
				reader.setCursor(ctx.getInput().length());
				throw BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand().createWithContext(reader);
			}
			
			var sender = ctx.getSource().getSender();
			
			sender.sendPlainMessage("Running " + plugin.toString());
			
			return SUCCESS;
		};
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> version() {
		return Arg.literal("version")
		  .requires(source -> hasNodePermission(source, "version"))
		  .executes(versionExecution());
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> update() {
		return Arg.literal("update")
		  .requires(source -> hasNodePermission(source, "update"))
		  .executes(ctx -> {
			  var sender = ctx.getSource().getSender();
			  var latest = requireUpdate();
			  
			  sender.sendMessage(latest.getUpdaterMessage());
			  sender.sendMessage(Component.text("[CustomCommand] ")
				 .append(Component
					.text("Click to download (/ccmd update download)", YELLOW)
					.clickEvent(ClickEvent.runCommand("ccmd update download"))));
			  
			  return SUCCESS;
		  });
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> updateDownload() {
		return Arg.literal("download")
		  .executes(ctx -> {
			  var sender = ctx.getSource().getSender();
			  var latest = requireUpdate();
			  
			  latest.createDownloadUpdateFuture().complete(sender);
			  
			  return SUCCESS;
		  });
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> updateInfo() {
		return Arg.literal("info")
		  .executes(ctx -> {
			  var sender = ctx.getSource().getSender();
			  var latest = requireUpdate();
			  
			  sender.sendMessage(Component.text("Version: ").append(Component.text(latest.version(), YELLOW)));
			  sender.sendMessage(Component.text("Download URL: ").append(Component.text(latest.downloadURL(), YELLOW).clickEvent(ClickEvent.openUrl(latest.downloadURL()))));
			  sender.sendMessage(Component.text("Description: ").append(Component.text(latest.description().replace("\n", "             \n"), YELLOW)));
			  
			  return SUCCESS;
		  });
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> commands() {
		return Arg.literal("commands")
		  .requires(source -> hasNodePermission(source, "commands"))
		  .executes(commandsCommand());
	}
	
	private com.mojang.brigadier.Command<CommandSourceStack> commandsCommand() {
		return ctx -> {
			var sender = ctx.getSource().getSender();
			
			String input;
			try {
				input = ctx.getArgument("selection", String.class);
			} catch(IllegalArgumentException e) {
				input = "";
			}
			
			var selected = List.of(input.split(" "));
			
			for(var command : CustomCommandRegistry.getLoadedCommands()) {
				var description = command.description();
				var permission = command.permission();
				var consoleOnly = command.consoleOnly();
				var enabled = command.enabled();
				var aliases = command.aliases();
				var cooldown = command.cooldown();
				var cooldownDuration = cooldown.rawDuration();
				var cooldownMessage = cooldown.message().serialize();
				
				sender.sendMessage(Component.text(command.name(), enabled ? GREEN : RED));
				sendConditional(sender, selected, "description", description, "A short description of what the command does");
				sendConditional(sender, selected, "permission", permission, "The permission players need to run the command");
				sendConditional(sender, selected, "aliases", aliases, "Commands that do the same things as this command with a different name");
				sendConditional(sender, selected, "console_only", consoleOnly, "Whether the command can only be run as the console");
				sendConditional(sender, selected, "cooldown", cooldownDuration, cooldownMessage);
				sendConditional(sender, selected, "children", command.children().stream().map(CommandSection::name).toList(), "The children of the command");
			}
			
			return SUCCESS;
		};
	}
	
	private SuggestionProvider<CommandSourceStack> commandsSuggestions() {
		var list = List.of("description", "permission", "console_only", "aliases", "cooldown", "children");
		
		return (_, builder) -> {
			var inputtedSelection = builder.getRemaining().split(" ");
			List<String> suggestions = new ArrayList<>(list);
			
			for(var item : inputtedSelection)
				suggestions.remove(item);
			
			for(var suggestion : suggestions) {
				var newLength = inputtedSelection.length - 1;
				
				if(list.contains(inputtedSelection[newLength]))
					newLength += 1;
				
				var array = new String[newLength];
				System.arraycopy(inputtedSelection, 0, array, 0, newLength);
				var before = String.join(" ", array);
				
				builder.suggest(before.isEmpty() ? suggestion : before + " " + suggestion);
			}
			
			return builder.buildFuture();
		};
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> commandsWith() {
		//addWithNodes(base, list, new ArrayList<>());
		
		return Arg.literal("with")
		  .then(Arg.varargs("selection")
			 .executes(commandsCommand())
			 .suggests(commandsSuggestions()));
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> command() {
		var base = Arg.literal("command")
		  .requires(source -> hasNodePermission(source, "command"))
		  .executes(_ -> {
			  throw Arg.simpleException("No command or command section specified");
		  });
		
		addCommandsNodes(base, new ArrayList<>(CustomCommandRegistry.getLoadedCommands()));
		
		return base;
	}
	
	private void addCommandsNodes(LiteralArgumentBuilder<CommandSourceStack> base, List<? extends CommandSection> list) {
		for(var section : list) {
			var child = Arg.literal(section.name())
			  .executes(commandCommand(section));
			
			if(!section.children().isEmpty())
				addCommandsNodes(child, section.children());
			
			base.then(child);
		}
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> reload() {
		return Arg.literal("reload")
		  .requires(source -> hasNodePermission(source, "reload"))
		  .executes(ctx -> {
			  var sender = ctx.getSource().getSender();
			  
			  if(isFolia())
				  throw Arg.simpleException("Can't reload commands on Folia");
			  
			  sender.sendPlainMessage("Reloading...");
			  
			  CustomCommandRegistry.reloadCommands();
			  sender.sendPlainMessage("Finished reloading! Check console for errors");
			  
			  return SUCCESS;
		  });
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> unload() {
		return Arg.literal("unload")
		  .requires(source -> hasNodePermission(source, "unload"))
		  .executes(ctx -> {
			  var sender = ctx.getSource().getSender();
			  
			  if(isFolia())
				  throw Arg.simpleException("Can't unload commands on Folia");
			  
			  sender.sendPlainMessage("Unloading commands...");
			  
			  CustomCommandRegistry.unregisterCommands();
			  sender.sendPlainMessage("Finished unloading commands");
			  
			  return SUCCESS;
		  });
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> load() {
		return Arg.literal("load")
		  .requires(source -> hasNodePermission(source, "load"))
		  .executes(ctx -> {
			  var sender = ctx.getSource().getSender();
			  
			  if(isFolia())
				  throw Arg.simpleException("Can't unregister commands on Folia");
			  
			  sender.sendPlainMessage("Registering commands...");
			  
			  CustomCommandRegistry.registerCommands(null, true);
			  sender.sendPlainMessage("Finished registering commands");
			  
			  return SUCCESS;
		  });
	}
	
	private com.mojang.brigadier.Command<CommandSourceStack> commandCommand(CommandSection section) {
		return ctx -> {
			var sender = ctx.getSource().getSender();
			var description = section.description();
			var permission = section.permission();
			var consoleOnly = section.consoleOnly();
			var enabled = section.enabled();
			var aliases = section.aliases();
			var cooldown = section.cooldown();
			var cooldownDuration = cooldown.rawDuration();
			var cooldownMessage = cooldown.message().serialize();
			
			sender.sendMessage(Component.text(section.name(), enabled ? GREEN : RED));
			sender.sendMessage(keyValue("description", description, "A short description of what the command does"));
			sender.sendMessage(keyValue("permission", permission, "The permission players need to run the command"));
			sender.sendMessage(keyValue("aliases", aliases, "Commands that do the same things as this command with a different name"));
			sender.sendMessage(keyValue("console_only", consoleOnly, "Whether the command can only be run as the console"));
			sender.sendMessage(keyValue("cooldown", cooldownDuration, cooldownMessage));
			sender.sendMessage(keyValue("children", section.children().stream().map(CommandSection::name).toList(), "The children of the command (section)"));
			
			return SUCCESS;
		};
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> help() {
		var base = Arg.literal("help")
		  .requires(source -> hasNodePermission(source, "help"))
		  .executes(_ -> {
			  throw Arg.simpleException("No command or command section specified");
		  });
		
		addHelpNodes(base, CustomCommandRegistry.getLoadedCommands());
		
		return base;
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> cooldowns() {
		return Arg.literal("cooldowns")
		  .requires(source -> hasNodePermission(source, "cooldowns"))
		  .executes(ctx -> {
			  var sender = ctx.getSource().getSender();
			  var map = Util.getCooldowns();
			  
			  sender.sendMessage(Component.text(map.isEmpty() ? "No cooldowns found currently" : "Cooldowns", YELLOW));
			  
			  for(var entry : map.entrySet()) {
				  var root = entry.getKey();
				  
				  for(var section : entry.getValue()) {
					  var lastExecutionTimes = section.getLastExecutionTimes();
					  
					  if(lastExecutionTimes.isEmpty())
						  continue;
					  
					  sender.sendMessage(Component.text(root.name(), WHITE));
				  }
			  }
			  
			  //TODO old code - renovate. New code above
			  for(var entry : CommandData.getData().entrySet()) {
				  var name = entry.getKey().name();
				  var lastExecutionTimes = entry.getValue().getLastExecutionTimes();
				  
				  if(lastExecutionTimes.isEmpty())
					  continue;
				  
				  sender.sendMessage(
					 Component
						.text("• ", GRAY)
						.append(Component.text(name, WHITE))
				  );
				  
				  for(var entry0 : lastExecutionTimes.entrySet()) {
					  var owner = entry0.getKey();
					  var lastExecutionTime = entry0.getValue();
					  
					  sender.sendMessage(Component.text("  ◦ ", GRAY)
						 .append(Component.text(owner.displayName(), YELLOW))
						 .append(Component.text(": ", WHITE))
						 .append(Component.text(lastExecutionTime.formatRemaining(), YELLOW)));
				  }
			  }
			  
			  return SUCCESS;
		  });
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> cooldownless() {
		return Arg.literal("cooldownless")
		  .requires(source -> hasNodePermission(source, "cooldownless"))
		  .then(
			 Arg.literal("run")
				.redirect(CustomCommandRegistry.getRootNode().toLiteral(), ctx -> {
					List<String> sectionNames = new ArrayList<>();
					var curCtx = ctx.getChild();
					
					// Future plans: if the custom command has one or more redirects
					do {
						sectionNames.addAll(curCtx.getNodes().stream().map(parsed -> parsed.getNode().getName()).toList());
					} while((curCtx = curCtx.getChild()) != null);
					
					var section = CommandSection.findSection(sectionNames);
					
					var sender = ctx.getSource().getSender();
					var owner = CooldownOwner.of(sender);
					
					if(owner == null)
						throw Arg.simpleException("Can't recognize sender class '" + sender.getClass().getName() + "'");
					
					var oldExecutionTime = section.getLastExecutionTime(owner);
					var executionTime = CooldownlessExecutionTime.temporary(() -> oldExecutionTime);
					
					section.setLastExecutionTime(owner, executionTime);
					
					return ctx.getSource();
				})
		  );
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> feature() {
		return Arg.literal("feature")
		  .requires(source -> hasNodePermission(source, "feature"));
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> toast() {
		return Arg.literal("toast")
		  //.requires(source -> source.getSender().getName().equals("DerOntey"))
		  .then(advancementToast())
		  .then(headToast())
		  .then(recipeToast())
		  .then(systemToast())
		  .then(tutorialToast());
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> advancementToast() {
		return Arg.literal("advancement")
		  .then(
			 Arg.stringArg("text")
				.then(
				  Arg.itemArg("icon")
					 .executes(ctx -> {
						 var text = ctx.getArgument("text", String.class);
						 var icon = ctx.getArgument("icon", ItemStack.class);
						 if(!(ctx.getSource().getExecutor() instanceof Player player))
							 throw Arg.simpleException("No player");
						 
						 try {
							 toastProvider.advancementToast(MiniMessage.miniMessage().deserialize(text), icon).show(player);
						 } catch(UnsupportedOperationException e) {
							 throw Arg.simpleException("The selected toast provider doesn't support advancement toasts");
						 }
						 
						 return SUCCESS;
					 })
				)
		  );
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> headToast() {
		return Arg.literal("head")
		  .then(
			 Arg.stringArg("text")
				.then(
				  Arg.playerProfilesArg("profile")
					 .executes(ctx -> {
						 var text = ctx.getArgument("text", String.class);
						 var icons = ctx.getArgument("profile", PlayerProfileListResolver.class).resolve(ctx.getSource());
						 if(!(ctx.getSource().getExecutor() instanceof Player player))
							 throw Arg.simpleException("No player");
						 
						 try {
							 for(var icon : icons)
								 toastProvider.headToast(MiniMessage.miniMessage().deserialize(text), icon).show(player);
						 } catch(UnsupportedOperationException e) {
							 throw Arg.simpleException("The selected toast provider doesn't support head toasts");
						 }
						 
						 return SUCCESS;
					 })
				)
		  );
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> recipeToast() {
		return Arg.literal("recipe")
		  .then(
			 Arg.stringArg("text")
				.then(
				  Arg.itemArg("icon")
					 .executes(ctx -> {
						 var text = ctx.getArgument("text", String.class);
						 var icon = ctx.getArgument("icon", ItemStack.class);
						 if(!(ctx.getSource().getExecutor() instanceof Player player))
							 throw Arg.simpleException("No player");
						 
						 try {
							 toastProvider.recipeToast(MiniMessage.miniMessage().deserialize(text), icon).show(player);
						 } catch(UnsupportedOperationException e) {
							 throw Arg.simpleException("The selected toast provider doesn't support recipe toasts");
						 }
						 
						 return SUCCESS;
					 })
				)
		  );
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> systemToast() {
		return Arg.literal("system")
		  .then(
			 Arg.stringArg("text")
			   .executes(ctx -> {
					var text = ctx.getArgument("text", String.class);
					if(!(ctx.getSource().getExecutor() instanceof Player player))
						throw Arg.simpleException("No player");
					
					try {
						toastProvider.systemToast(MiniMessage.miniMessage().deserialize(text)).show(player);
					} catch(UnsupportedOperationException e) {
						throw Arg.simpleException("The selected toast provider doesn't support system toasts");
					}
					
					return SUCCESS;
				})
		  );
	}
	
	private LiteralArgumentBuilder<CommandSourceStack> tutorialToast() {
		var builder = Arg.literal("tutorial")
		  .then(
			 Arg.stringArg("text")
		  );
		
		thenEnumLiterals(builder, TutorialToast.Icon.values(), (icon, literal) -> literal.executes(ctx -> {
			var text = ctx.getArgument("text", String.class);
			if(!(ctx.getSource().getExecutor() instanceof Player player))
				throw Arg.simpleException("No player");
			
			try {
				toastProvider.tutorialToast(MiniMessage.miniMessage().deserialize(text), (TutorialToast.Icon) icon).show(player);
			} catch(UnsupportedOperationException e) {
				throw Arg.simpleException("The selected toast provider doesn't support tutorial toasts");
			}
			
			return SUCCESS;
		}));
		
		return builder;
	}
	
	//private LiteralArgumentBuilder<CommandSourceStack> cooldown() {
	//	return Arg.literal("cooldown");
	//}
	//
	//private LiteralArgumentBuilder<CommandSourceStack> cooldownSet() {
	//	return Arg.literal("set");
	//}
	//
	//private LiteralArgumentBuilder<CommandSourceStack> cooldownSetPlayer() {
	//	return Arg.literal("player")
	//	  .then(Arg.playerProfilesArg("player"));
	//}
	//
	//private LiteralArgumentBuilder<CommandSourceStack> cooldownSetConsole() {
	//	return Arg.literal("console");
	//}
	//
	//private LiteralArgumentBuilder<CommandSourceStack> cooldownSetBlock() {
	//	return Arg.literal("block")
	//	  .then(
	//		 Arg.blockLocationArg("location")
	//		   .then(
	//		     Arg.worldArg("world")
	//		   )
	//	  );
	//}
	//
	//private LiteralArgumentBuilder<CommandSourceStack> cooldownTimes() {
	//	return Arg.literal("convert")
	//	  .then(cooldownTimeBasic())
	//	  .then(cooldownTimeContinuing())
	//	  .then(cooldownTimeDisabledPermanent())
	//	  .then(cooldownTimeDisabledTemporary()); //TODO infinite recursion
	//}
	//
	//private LiteralCommandNode<CommandSourceStack> cooldownTimeDisabledTemporary() {
	//
	//	var node = Arg.literal("disabled_temporary").build();
	//	var redirectNode = Arg.literal("convert")
	//	  .then(cooldownTimeBasic())
	//	  .then(cooldownTimeContinuing())
	//	  .then(cooldownTimeDisabledPermanent())
	//	  .then(node)
	//	  .build();
	//
	//	return node;
	//}
	//
	//private LiteralArgumentBuilder<CommandSourceStack> cooldownTimeDisabledPermanent() {
	//	return Arg.literal("disabled_permanent");
	//}
	//
	//private LiteralArgumentBuilder<CommandSourceStack> cooldownTimeBasic() {
	//	return Arg.literal("basic")
	//	  .then(Arg.longArg("time-millis", -1L));
	//}
	//
	//private LiteralArgumentBuilder<CommandSourceStack> cooldownTimeContinuing() {
	//	return Arg.literal("continuing")
	//	  .then(Arg.stringArg("remaining"));
	//}
}

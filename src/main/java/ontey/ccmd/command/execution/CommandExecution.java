package ontey.ccmd.command.execution;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.NonNull;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import ontey.api.command.argument.Arg;
import ontey.api.command.registry.CommandRegistry;
import ontey.api.lambda.ThrowingRunnable;
import ontey.ccmd.Main;
import ontey.ccmd.command.context.ParseContext;
import org.bukkit.Bukkit;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.command.VanillaCommandWrapper;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;

import static ontey.api.command.Command.SUCCESS;
import static ontey.ccmd.Main.plugin;
import static ontey.ccmd.shared.SharedConstants.logger;

public record CommandExecution(@NonNull List<@NonNull String> commands, boolean runAsConsole,
                               boolean broadcast) implements Execution {
	
	@Override
	public @NonNull Command<CommandSourceStack> parseExecution(@NonNull ParseContext context) {
		return ctx -> {
			var globalScheduler = Bukkit.getServer().getGlobalRegionScheduler();
			var regionScheduler = Bukkit.getServer().getRegionScheduler();
			var papiOwner = ctx.getSource().getExecutor() instanceof Player player && Main.isPlaceholderApiEnabled() ? player : null;
			
			if(runAsConsole) {
				var sender = Bukkit.getConsoleSender();
				globalScheduler.execute(plugin, () -> runCommandsHandled(sender, VanillaCommandWrapper.getListener(sender), papiOwner));
			}
			
			if(broadcast) {
				for(var player : Bukkit.getOnlinePlayers())
					player.getScheduler().run(plugin, _ -> runCommandsHandled(player, VanillaCommandWrapper.getListener(player), papiOwner), null);
			}
			
			if(!runAsConsole && !broadcast) {
				var executor = ctx.getSource().getExecutor();
				CommandSender sender = switch(executor) {
					case Player player -> player;
					case null -> ctx.getSource().getSender();
					default -> throw Arg.simpleException("The specified executor can not run commands!");
				};
				
				Runnable task = () -> runCommandsHandled(sender, VanillaCommandWrapper.getListener(sender), papiOwner);
				
				if(sender instanceof BlockCommandSender blockSender)
					regionScheduler.execute(plugin, blockSender.getBlock().getLocation(), task);
				else
					globalScheduler.execute(plugin, task);
			}
			//TODO Add own placeholders to commands
			//TODO add own actions to commands when prefixing with '@' like '@javascript player.sendPlainMessage("Hello, World!")'
			
			//scrapped TODO custom return values. Try to intercept minecraft's /return command (best solution). If not possible, add '@return <int>' action and possibility in javascript action.
			//Use variables or player-specific data
			return SUCCESS;
		};
	}
	
	private void runCommands(CommandSourceStack source, Player papiOwner) throws CommandSyntaxException {
		var commandRegistry = ((CraftServer) Bukkit.getServer()).getServer().getCommands();
		var dispatcher = commandRegistry.getDispatcher();
		
		for(String command : commands) {
			if(papiOwner != null)
				command = PlaceholderAPI.setPlaceholders(papiOwner, command);
			
			dispatcher.execute(command, (net.minecraft.commands.CommandSourceStack) source);
		}
	}
	
	private void runCommandsHandled(CommandSender sender, CommandSourceStack source, Player papiOwner) {
		handleCommandExceptions(sender, () -> runCommands(source, papiOwner));
	}
	
	private void handleCommandExceptions(CommandSender sender, ThrowingRunnable<CommandSyntaxException> action) {
		try {
			action.run();
		} catch(CommandSyntaxException e) {
			var message = e.componentMessage();
			
			if(sender.hasPermission("ccmd.admin"))
				sender.sendMessage(Component.text("[CustomCommand] A command in your custom command threw an exception, see below", NamedTextColor.RED));
			else
				logger.error("A command in a custom command threw an exception, see below. This should be fixed asap");
			
			if(message != null)
				sender.sendMessage(message);
		}
	}
	
	@Override
	public @NotNull Map<String, Object> serialize() {
		return Map.of(
		  "type", "command",
		  "command", Map.of(
			 "commands", commands,
			 "run-as-console", runAsConsole,
			 "broadcast", broadcast
		  )
		);
	}
}

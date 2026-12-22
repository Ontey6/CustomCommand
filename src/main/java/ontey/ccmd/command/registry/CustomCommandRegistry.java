package ontey.ccmd.command.registry;

import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import lombok.Getter;
import lombok.NonNull;
import net.minecraft.commands.Commands;
import ontey.api.config.yaml.file.YamlFile;
import ontey.api.filelog.FileLog;
import ontey.ccmd.command.CustomCommand;
import ontey.ccmd.command.CustomCommandNode;
import ontey.ccmd.command.RootCustomCommandNode;
import ontey.ccmd.command.context.ParseContext;
import ontey.ccmd.command.exception.ParseException;
import ontey.ccmd.command.parser.CustomCommandParser;
import ontey.ccmd.config.CustomCommandConfig;
import ontey.ccmd.cooldown.CooldownManager;
import ontey.ccmd.plugincommand.CustomCommandCommand;
import ontey.ccmd.shared.SharedConstants;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static ontey.ccmd.Main.plugin;
import static ontey.ccmd.command.registry.Util.*;
import static ontey.ccmd.shared.SharedConstants.*;

public final class CustomCommandRegistry {
	
	@NonNull
	private static final List<CustomCommandNode> loadedCommands = new ArrayList<>();
	
	@Getter
	private static RootCustomCommandNode rootNode = new RootCustomCommandNode();
	
	// internal flag to prevent a bug:
	// /minecraft:reload calls the COMMANDS lifecycle listener.
	private static boolean alreadyDidPaperRegistration = false;
	
	public static List<CustomCommandNode> getRegisteredCommandNodes() {
		return List.copyOf(loadedCommands);
	}
	
	public static List<CustomCommand> getLoadedCommands() {
		return loadedCommands.stream().map(CustomCommandNode::getCustomCommand).toList();
	}
	
	public static Commands getCommandUtil() {
		return ((CraftServer) Bukkit.getServer()).getServer().getCommands();
	}
	
	@Contract("null, false -> fail")
	public static void registerCommands(@Nullable LifecycleEventManager<?> lifecycleManager, boolean runtime) {
		assert runtime || lifecycleManager != null;
		
		loadedCommands.clear();
		
		Set<String> registeredCommandNameCache = new HashSet<>();
		
		FileLog fileLog = new FileLog(logger, dataDirectory.resolve("logs").toFile());
		
		try {
			for(var command : getCommands(fileLog)) {
				try {
					if(!registeredCommandNameCache.add(command.name())) {
						logger.warn("The command '{}' is a duplicate and will not be loaded/registered.", command.name());
						continue;
					}
					
					var parseContext = new ParseContext(command.name(), true);
					
					var root = command.build(parseContext);
					
					loadedCommands.add(root);
					
					if(command.enabled())
						rootNode.addChild(root);
				} catch(ParseException e) {
					logger.error(e.getMessage());
					fileLog.saveStackTrace(e);
				} catch(Exception e) {
					logger.error("An unexpected exception occurred");
					fileLog.saveStackTrace(e);
				}
			}
			
			if(runtime) {
				registerCommandsNMS();
				resendCommands();
				CooldownManager.loadCooldowns();
			} else {
				registerCommandsPaper(lifecycleManager);
			}
			
		} catch(ParseException e) {
			logger.error(e.getMessage());
			fileLog.saveStackTrace(e);
		} catch(Exception e) {
			logger.error("An unexpected exception occurred");
			fileLog.saveStackTrace(e);
		}
	}
	
	public static void registerCommandsPaper(@NonNull LifecycleEventManager<?> lifecycleManager) {
		lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS, event -> {
			if(alreadyDidPaperRegistration)
				return;
			
			for(var command : loadedCommands) {
				var ccmd = command.getCustomCommand();
				if(ccmd.enabled()) {
					var description = ccmd.description();
					var aliases = ccmd.aliases();
					
					event.registrar().register(command, description, aliases);
				}
			}
			
			// Don't register the plugin command here as this is only called on the first start and OnteyAPI handles the registration
			//event.registrar().register(new CustomCommandCommand().build().root());
			
			alreadyDidPaperRegistration = true;
		});
	}
	
	public static void registerCommandsNMS() {
		var commands = ((CraftServer) Bukkit.getServer()).getServer().getCommands();
		var dispatcher = commands.getDispatcher();
		var rootNode = dispatcher.getRoot();
		
		for(var command : loadedCommands) {
			var ccmd = command.getCustomCommand();
			
			if(!ccmd.enabled())
				continue;
			
			registerWithNamespaceAndAliases(rootNode, command, ccmd.aliases());
			//rootNode.addChild((LiteralCommandNode) unwrapNode(command));
			//rootNode.addChild((LiteralCommandNode) unwrapNode(PaperBrigadier.copyLiteral(pluginMeta.namespace() + ":" + ccmd.name(), command)));
			//
			//for(var alias : ccmd.aliases()) {
			//	rootNode.addChild((LiteralCommandNode) unwrapNode(PaperBrigadier.copyLiteral(alias, command)));
			//	rootNode.addChild((LiteralCommandNode) unwrapNode(PaperBrigadier.copyLiteral(pluginMeta.namespace() + ":" + alias, command)));
			//}
		}
		
		var namespace = plugin.namespace();
		List.of("custom-command", "ccmd", namespace + ":custom-command", namespace + ":ccmd").forEach(rootNode::removeCommand);
		
		var ccmd = new CustomCommandCommand();
		var command = ccmd.build().root();
		registerWithNamespaceAndAliases(rootNode, command, ccmd.getAliases());
		
		//rootNode.addChild((LiteralCommandNode) command);
	}
	
	/// Reloads all commands.
	///
	/// All the steps it takes:
	/// - Unregister all custom commands (Remove all `CustomCommandNode`s from the root node)
	/// - Clear [#loadedCommands]
	/// - Parse the YAML and create `CustomCommand`s (see [#getCommands(FileLog)])
	/// - Register new nodes to the root node
	/// - Send packets to update clients
	
	public static void reloadCommands() {
		if(isFolia())
			throw new UnsupportedOperationException("Can't reload commands on folia");
		
		if(plugin == null)
			throw new UnsupportedOperationException("Can't reload commands before the plugin loads, plugin instance not present");
		
		unregisterCommands(false);
		
		registerCommands(null, true);
	}
	
	public static void resendCommands(@NonNull Player player) {
		player.getScheduler().run(plugin, _ -> getCommandUtil().sendCommands(((CraftPlayer) player).getHandle()), null);
	}
	
	public static void resendCommands() {
		for(var player : Bukkit.getOnlinePlayers())
			resendCommands(player);
	}
	
	public static void unregisterCommands() {
		unregisterCommands(true);
	}
	
	public static void unregisterCommands(boolean resendCommands) {
		if(isFolia())
			throw new UnsupportedOperationException("Can't unregister commands on folia");
		
		CooldownManager.saveCooldowns();
		
		List<CommandNode<?>> oldCommands = new ArrayList<>(loadedCommands.size()); //TODO add changes system to show what commands were changed
		Set<String> oldCommandNames = getCommandNames();
		
		var commands = getCommandUtil();
		var dispatcher = commands.getDispatcher();
		var vanillaRoot = dispatcher.getRoot();
		
		synchronized(vanillaRoot) {
			vanillaRoot.getChildren().forEach(node -> {
				if(oldCommandNames.contains(node.getName()))
					oldCommands.add(node);
			});
		}
		
		for(var oldNode : oldCommands)
			vanillaRoot.removeCommand(oldNode.getName());
		
		loadedCommands.clear();
		rootNode = new RootCustomCommandNode();
		
		if(resendCommands)
			for(var player : Bukkit.getOnlinePlayers())
				player.getScheduler().run(plugin, _ -> commands.sendCommands(((CraftPlayer) player).getHandle()), null);
	}
	
	private static Set<String> getCommandNames() {
		Set<String> names = new HashSet<>(loadedCommands.size() * 2 * 2);
		
		var namespace = pluginMeta.namespace();
		for(var command : getLoadedCommands()) {
			names.add(command.name());
			names.add(namespace + ":" + command.name());
			
			for(var alias : command.aliases()) {
				names.add(alias);
				names.add(namespace + ":" + alias);
			}
		}
		
		return names;
	}
	
	private static List<CustomCommand> getCommands(FileLog fileLog) {
		List<CustomCommand> out = new ArrayList<>();
		
		for(File file : getCommandFiles(fileLog))
			addCommands(file, out, fileLog);
		
		return out;
	}
	
	public static File[] getCommandFiles(FileLog fileLog) {
		File dir = dataDirectory.resolve("commands").toFile();
		
		if(!dir.exists())
			createCommandsDirectoryAndExamples(dir, fileLog);
		
		var cooldownsFile = dataDirectory.resolve("cooldowns.yml").toFile();
		var configFile = dataDirectory.resolve("config.yml").toFile();
		
		if(!cooldownsFile.exists()) {
			try {
				copyResource("cooldowns.yml", "cooldowns.yml");
			} catch(IOException e) {
				logger.warn("Couldn't create cooldowns.yml");
				fileLog.saveStackTrace(e);
			}
		}
		
		try {
			SharedConstants.cooldownStorage = new YamlFile(cooldownsFile);
			cooldownStorage.load();
		} catch(IOException e) {
			throw new IllegalStateException("Couldn't load cooldowns.yml");
		}
		
		if(!configFile.exists()) {
			try {
				copyResource("config.yml", "config.yml");
			} catch(IOException e) {
				throw new IllegalStateException("Couldn't create config");
			}
		}
		
		try {
			SharedConstants.config = new CustomCommandConfig(dataDirectory);
		} catch(IOException e) {
			throw new IllegalStateException("Couldn't load config");
		}
		
		return getFiles(dir);
	}
	
	private static void createCommandsDirectoryAndExamples(File commandsDirectory, FileLog fileLog) {
		if(!commandsDirectory.mkdirs())
			throw new IllegalStateException("Could not create commands directory");
		
		try {
			copyResource("examples.yml", "commands/examples.yml");
			copyResource("message.js", "javascript/message.js");
		} catch(Exception e) {
			logger.warn("Couldn't create examples (examples.yml or message.js)");
			fileLog.saveStackTrace(e);
		}
	}
	
	private static void copyResource(String resourcePath, String outputPath) throws IOException {
		URL url = CustomCommandRegistry.class.getClassLoader().getResource(resourcePath);
		
		if(url == null)
			throw new FileNotFoundException("Could not find the " + resourcePath + " resource in the JAR, not copying it");
		
		URLConnection connection = url.openConnection();
		connection.setUseCaches(false);
		var resource = dataDirectory.resolve(outputPath);
		resource.getParent().toFile().mkdirs();
		
		if(resource.toFile().exists())
			throw new FileAlreadyExistsException("Target file for " + resourcePath + " already exists");
		
		var inputStream = connection.getInputStream();
		Files.copy(inputStream, resource);
		inputStream.close();
	}
	
	private static void addCommands(File file, List<CustomCommand> out, FileLog fileLog) {
		var config = new YamlFile(file);
		
		try {
			config.loadWithComments();
		} catch(IOException e) {
			logger.error("Couldn't load command file {}. The plugin will continue without this file.", file.getName());
			fileLog.saveStackTrace(e);
		}
		
		for(String name : config.getKeys(false)) {
			if(name == null) {
				logger.warn("Encountered a null key in file '{}', skipping it. This is not normal behavior.", file.getName());
				continue;
			}
			
			var section = config.getSection(name);
			
			if(section == null) {
				logger.warn("Encountered a null section with key '{}' in file '{}', skipping it. This is not normal behavior.", name, file.getName());
				continue;
			}
			
			CustomCommand cmd;
			
			try {
				cmd = CustomCommandParser.parseYaml(section, file);
			} catch(Exception e) {
				// DO NOT CHANGE 'this command' TO 'it'. IT CHANGES CONTEXT.
				logger.warn("Encountered an exception while parsing command '{}' in file '{}'. Skipping this command.", name, file.getName());
				fileLog.saveStackTrace(e);
				continue;
			}
			
			out.add(cmd);
		}
	}
	
	private static File[] getFiles(File dir) {
		File[] yamlFiles = dir.listFiles((_, name) -> name.endsWith(".yml") || name.endsWith(".yaml"));
		File[] dirs = dir.listFiles(File::isDirectory);
		
		if(dirs == null || dirs.length == 0)
			return yamlFiles != null ? yamlFiles : new File[0];
		
		File[] out = yamlFiles != null ? yamlFiles : new File[0];
		
		for(File directory : dirs)
			out = concat(out, getFiles(directory));
		
		return out;
	}
	
	private static File[] concat(File[] first, File[] second) {
		int len = first.length + second.length;
		File[] out = new File[len];
		
		System.arraycopy(first, 0, out, 0, first.length);
		System.arraycopy(second, 0, out, first.length, second.length);
		
		return out;
	}
}

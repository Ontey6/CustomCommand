package ontey.ccmd.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NonNull;
import lombok.experimental.Accessors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.Style;
import ontey.api.command.argument.Arg;
import ontey.ccmd.command.component.ArgumentCommandComponent;
import ontey.ccmd.command.component.CommandComponent;
import ontey.ccmd.command.config.CustomCommandConfig;
import ontey.ccmd.command.context.ParseContext;
import ontey.ccmd.command.execution.Execution;
import ontey.ccmd.command.registry.CustomCommandRegistry;
import ontey.ccmd.cooldown.Cooldown;
import ontey.ccmd.cooldown.execution.ExecutionTime;
import ontey.ccmd.cooldown.owner.CooldownOwner;
import ontey.ccmd.text.Placeholder;
import ontey.ccmd.text.PlaceholderFormat;
import ontey.ccmd.text.PlaceholderReplacer;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.craftbukkit.command.VanillaCommandWrapper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import static net.kyori.adventure.text.format.NamedTextColor.GRAY;
import static ontey.ccmd.shared.SharedConstants.config;

@Getter
@Accessors(fluent = true)
@EqualsAndHashCode(doNotUseGetters = true)
public class CommandSection implements ComponentLike {
	
	private static final String DEFAULT_PATH_DELIMITER = ".";
	
	private static final Component COMPONENT_DEFAULT_PATH_DELIMITER = Component.text(DEFAULT_PATH_DELIMITER);
	
	private static Boolean unsafePathComponentCreationWorks = null;
	
	@NonNull
	@Getter
	protected final String name;
	
	@NonNull
	@Getter
	protected final List<@NonNull String> aliases;
	
	@Nullable
	@Getter
	protected final String description;
	
	/// The specified permission of this section.
	/// Note that this is just the raw value parsed from the YAML, which means, that:
	/// - An empty permissions field will return an empty String (means none whatsoever)
	/// - This will never equal the default permission (if not specifically set to that value, of course...)
	/// - A null value of this plain permission doesn't mean anyone can use it
	///
	/// For testing if a player has the permission, you should use [#permissionOrDefault()] which respects default and available-for-all permissions
	
	@Nullable
	@Getter
	protected final String permission;
	
	@Getter
	protected final boolean consoleOnly;
	
	@NonNull
	@Getter
	protected final Cooldown cooldown;
	
	@Getter
	protected final boolean enabled;
	
	/// This section's root.
	
	@NonNull
	@EqualsAndHashCode.Exclude
	protected final CustomCommand root;
	
	/// This section's parent section.
	/// Null if this is a [CustomCommand].
	
	@Nullable
	protected final CommandSection parent;
	
	/// The times certain players/consoles last executed this
	
	@Nullable
	@EqualsAndHashCode.Exclude
	protected final Map<CooldownOwner, ExecutionTime> lastExecutionTimes;
	
	@EqualsAndHashCode.Exclude
	protected final Map<CooldownOwner, PlayerSectionData> playerSectionData = new ConcurrentHashMap<>();
	
	/// This section or command's [CommandComponent]
	
	protected final @NonNull CommandComponent component;
	
	private static final Function<CommandSection, @Nullable String> DEFAULT_PERMISSION_REPLACER = section -> {
		var replacer = new PlaceholderReplacer(List.of(new Placeholder("path", PlaceholderFormat.DEFAULT, arguments -> {
			var delimiter = ".";
			if(arguments.hasNext())
				delimiter = arguments.pop();
			
			return section.path(delimiter);
		})));
		
		var value = replacer.format(config.getString("permission.default-permission.value", "ccmd.command.<path>"));
		
		return value.isEmpty() ? null : value;
	};
	
	@EqualsAndHashCode.Exclude
	@Nullable
	private final String defaultPermission;
	
	/// An unmodifiable list of this section or command's children
	
	protected @NonNull List<CommandSection> children = new ArrayList<>();
	
	/// Whether this command (section) is frozen.
	/// When frozen, [#addChild] will not work.
	
	@Accessors(fluent = false)
	@EqualsAndHashCode.Exclude
	protected boolean frozen = false;
	
	/// Caches
	///
	/// @see #path()
	/// @see #naturalPath()
	/// @see #shortPath()
	
	@Nullable
	@EqualsAndHashCode.Exclude
	protected String pathCache, naturalPathCache, shortPathCache;
	
	/// Caches
	///
	/// @see #shortPathComponent()
	/// @see #pathComponent()
	
	@Nullable
	@EqualsAndHashCode.Exclude
	protected Component componentPathCache, componentNaturalPathCache, componentShortPathCache;
	
	@Nullable
	@EqualsAndHashCode.Exclude
	protected Command<CommandSourceStack> command;
	
	public CommandSection(@NonNull CustomCommand root, @NonNull CommandSection parent, @NonNull CustomCommandConfig values, @NonNull CommandComponent component) {
		this.name = values.name();
		this.aliases = values.aliases();
		this.description = values.description();
		this.permission = values.permission();
		this.consoleOnly = values.consoleOnly();
		this.cooldown = values.cooldown();
		this.enabled = values.enabled();
		
		this.root = root;
		this.parent = parent;
		this.lastExecutionTimes = cooldown.isZero() ? null : new ConcurrentHashMap<>();
		this.component = component;
		this.defaultPermission = DEFAULT_PERMISSION_REPLACER.apply(this);
	}
	
	/// Constructor for CustomCommand.
	/// Needed as Java doesn't allow using `this` before calling the super constructor, so `root` otherwise couldn't be resolved.
	///
	/// @see CommandSection(CustomCommand, CommandSection, CustomCommandConfig, CommandComponent)
	
	protected CommandSection(@NonNull CustomCommandConfig values, @NonNull CommandComponent component) {
		if(!(this instanceof CustomCommand ccmd))
			throw new UnsupportedOperationException("Constructor for CustomCommand called by different class '" + getClass().getName() + "'");
		
		this.name = values.name();
		this.aliases = values.aliases();
		this.description = values.description();
		this.permission = values.permission();
		this.consoleOnly = values.consoleOnly();
		this.cooldown = values.cooldown();
		this.enabled = values.enabled();
		
		this.root = ccmd;
		this.parent = null;
		this.lastExecutionTimes = cooldown.isZero() ? null : new ConcurrentHashMap<>();
		this.component = component;
		this.defaultPermission = DEFAULT_PERMISSION_REPLACER.apply(this);
	}
	
	/// Finds the section to which the path points
	///
	/// @param delimiter The delimiter in between the section names
	/// @param base The base section to start searching from. If null, this will search from the root
	/// @return The found section or null if none could be found
	
	@Nullable
	public static CommandSection findSection(@Nullable CommandSection base, @NonNull String path, @NonNull String delimiter) {
		String[] sectionNames = path.split(Pattern.quote(delimiter));
		
		return findSection(base, List.of(sectionNames));
	}
	
	/// Finds the section to which the path points
	///
	/// @param delimiter The delimiter in between the section names
	/// @return The found section or null if none could be found
	
	@Nullable
	public static CommandSection findSection(@NonNull String path, @NonNull String delimiter) {
		String[] sectionNames = path.split(Pattern.quote(delimiter));
		
		return findSection(List.of(sectionNames));
	}
	
	/// Finds the section to which the path points
	///
	/// @param sectionNames A list Holding the names leading to the section in order
	/// @param base The base section to start searching from. If null, this will search from the root
	/// @return The found section or null if none could be found
	
	public static CommandSection findSection(@Nullable CommandSection base, @NonNull List<@NonNull String> sectionNames) {
		for(String sectionName : sectionNames) {
			var next = findNextSection(base, sectionName);
			
			if(next == null)
				return null;
			
			base = next;
		}
		
		return base;
	}
	
	/// Finds the section to which the path points
	///
	/// @param sectionNames A list Holding the names leading to the section in order
	/// @return The found section or null if none could be found
	
	public static CommandSection findSection(@NonNull List<@NonNull String> sectionNames) {
		return findSection(null, sectionNames);
	}
	
	@Nullable
	private static CommandSection findNextSection(@Nullable CommandSection current, @NonNull String next) {
		var loop = current == null ? CustomCommandRegistry.getLoadedCommands() : current.children;
		
		for(var section : loop)
			if(section.name().equals(next))
				return section;
		
		return null;
	}
	
	/// Freezes this command (section) and all children.
	///
	/// @see #isFrozen()
	
	public void freeze() {
		frozen = true;
		children = List.copyOf(children);
		
		for(var child : children)
			child.freeze();
	}
	
	/// Adds a child to this command (section).
	///
	/// @throws UnsupportedOperationException If [#isFrozen()]
	
	public void addChild(@NonNull CommandSection section) throws UnsupportedOperationException {
		if(isFrozen())
			throw new UnsupportedOperationException("Can't add children to a frozen command");
		
		children.add(section);
	}
	
	@Nullable
	public String permissionOrDefault() {
		if(config.getBoolean("permission.default-permission.use") && permission == null)
			return defaultPermission;
		else if(permission != null && permission.isEmpty())
			return null;
		else
			return permission;
	}
	
	@Nullable
	public ExecutionTime getLastExecutionTime(@NonNull CooldownOwner owner) {
		if(lastExecutionTimes == null)
			return null;
		
		return lastExecutionTimes.get(owner);
	}
	
	public void setLastExecutionTime(@NonNull CooldownOwner owner, @Nullable ExecutionTime executionTime) {
		if(lastExecutionTimes == null)
			return;
		
		if(executionTime != null)
			lastExecutionTimes.put(owner, executionTime);
		else
			lastExecutionTimes.remove(owner);
	}
	
	public void setLastExecutionTimeToNext(@NonNull CooldownOwner owner) {
		var lastExecutionTime = getLastExecutionTime(owner);
		
		if(lastExecutionTime != null)
			setLastExecutionTime(owner, lastExecutionTime.createNext());
		else if(lastExecutionTimes != null)
			setLastExecutionTime(owner, ExecutionTime.basic(cooldown));
	}
	
	@NonNull
	public Map<CooldownOwner, ExecutionTime> getLastExecutionTimes() {
		return lastExecutionTimes == null ? Map.of() : Map.copyOf(lastExecutionTimes);
	}
	
	public boolean ignoreNextCooldown(@NonNull CooldownOwner owner) {
		var data = playerSectionData.get(owner);
		
		return data != null && data.ignoreNextCooldown();
	}
	
	public boolean ignoreCooldowns(@NonNull CooldownOwner owner) {
		var data = playerSectionData.get(owner);
		
		return data != null && data.ignoreCooldowns();
	}
	
	public void computePlayerData(CooldownOwner owner, Consumer<PlayerSectionData> dataConsumer) {
		playerSectionData.compute(owner, (_, x) -> {
			if(x == null)
				x = new PlayerSectionData(false, false);
			
			dataConsumer.accept(x);
			return x;
		});
	}
	
	/// @return The path from the root to this section in a pattern like this: `<root>.<child1>.<child2>.<this>`. Uses `.` as the delimiter
	
	@NonNull
	public String path() {
		if(pathCache != null)
			return pathCache;
		
		return pathCache = path(DEFAULT_PATH_DELIMITER);
	}
	
	/// @param delimiter The delimiter between each section in the String
	/// @return The path from the root to this section in a pattern like this: `<root>.<child1>.<child2>.<this>` or `<root> <child1> <child2> <this>`
	
	@NonNull
	public String path(@NonNull String delimiter) {
		var sb = new StringBuilder();
		
		var cur = this;
		
		sb.insert(0, this.name());
		
		while((cur = cur.parent) != null) {
			sb.insert(0, delimiter);
			sb.insert(0, cur.name());
		}
		
		return sb.toString();
	}
	
	/// @param delimiter The delimiter between each section in the String. If no color is specified on the delimiter, it is gray
	/// @return The path from the root to this section in a pattern like this: `<root>.<child1>.<child2>.<this>` or `<root> <child1> <child2> <this>`
	
	@NonNull
	public Component pathComponent(@NonNull Component delimiter) {
		delimiter = delimiter.colorIfAbsent(GRAY);
		
		List<String> names = createNames();
		
		List<Component> children = createChildrenComponents(names, delimiter);
		
		return createComponent(children);
	}
	
	public Component pathComponent() {
		if(componentPathCache != null)
			return componentPathCache;
		
		return componentPathCache = pathComponent(COMPONENT_DEFAULT_PATH_DELIMITER);
	}
	
	private List<String> createNames() {
		List<String> names = new ArrayList<>();
		
		var cur = this;
		
		do
			names.add(cur.name());
		while((cur = cur.parent) != null);
		
		return names;
	}
	
	private List<Component> createChildrenComponents(List<String> names, Component delimiter) {
		List<Component> children = new ArrayList<>(names.size() * 2 - 1);
		
		children.add(Component.text(names.getFirst()));
		
		for(int i = 1; i < names.size(); i++) {
			children.add(Component.text(names.get(i)));
			children.add(delimiter);
		}
		
		return children;
	}
	
	private Component createComponent(List<Component> children) {
		if(unsafePathComponentCreationWorks == false)
			return createComponentSafe(children);
		
		try {
			return createComponentUnsafe(children);
		} catch(Exception e) {
			unsafePathComponentCreationWorks = false;
			return createComponentSafe(children);
		}
	}
	
	/// Tries to create a component using the internal method so the children list doesn't have to be copied
	
	private Component createComponentUnsafe(List<Component> children) throws Exception {
		var clazz = Class.forName("net.kyori.adventure.text.TextComponentImpl");
		var method = clazz.getDeclaredMethod("create", List.class, Style.class, String.class);
		
		method.setAccessible(true);
		
		return (TextComponent) method.invoke(null, children, Style.empty(), "");
	}
	
	private Component createComponentSafe(List<Component> children) {
		var builder = Component.text();
		
		for(var child : children)
			builder.append(child);
		
		return builder.build();
	}
	
	/// @return The path from the root to this section in a pattern as in the help command: `<root> <child1> <child2> <this>`. Uses spaces as the delimiter
	
	@NonNull
	public String naturalPath() {
		if(naturalPathCache != null)
			return naturalPathCache;
		
		return naturalPathCache = path(" ");
	}
	
	/// @return A `/ccmd help` command leading to this [CommandSection]
	
	@NonNull
	public String helpCommand() {
		return "ccmd help " + naturalPath();
	}
	
	/// @return A shortened version of the path from the root to this section.
	///         - If this is a [CustomCommand]: `<name>`
	///         - If this is a direct child (`parent instanceof CustomCommand`): `<root>:<name>`
	///         - If this is a distant child: `<root>...<name>`
	
	public String shortPath() {
		if(shortPathCache != null)
			return shortPathCache;
		
		if(parent != null) {
			var delimiter = parent instanceof CustomCommand ? ":" : "...";
			
			return shortPathCache = root.name() + delimiter + name();
		} else {
			return shortPathCache = name();
		}
	}
	
	@NonNull
	public Component shortPathComponent() {
		return shortPathComponent0()
		  .hoverEvent(HoverEvent.showText(Component.text(naturalPath())))
		  .clickEvent(ClickEvent.runCommand(helpCommand()));
	}
	
	private Component shortPathComponent0() {
		if(shortPathCache != null)
			return componentShortPathCache;
		
		if(parent != null) {
			var delimiter = Component.text(parent instanceof CustomCommand ? ":" : "...", GRAY);
			
			return componentShortPathCache = Component
			  .text(root.name())
			  .append(delimiter)
			  .append(Component.text(name()));
		} else {
			return componentShortPathCache = Component.text(name());
		}
	}
	
	/// Builds this command section into a [CommandNode] (including the children) and returns it.
	
	public @NonNull CommandNode<CommandSourceStack> build(@NonNull ParseContext context) {
		var execution = component().execution();
		var requirement = component().requirement();
		
		createCommand(context, execution);
		
		Predicate<CommandSourceStack> brigRequirement = requirement == null
		  ? null
		  : requirement.parseRequirement(context.withSection("requires"));
		
		var permission = permissionOrDefault();
		
		Predicate<CommandSourceStack> check =
		  source -> (permission == null || source.getSender().hasPermission(permission))
		    && (!consoleOnly() || isConsole(source.getSender()));
		
		var finalRequirement = brigRequirement == null
		  ? check
		  : check.and(brigRequirement);
		
		var base = createBase(context, command, finalRequirement);
		
		for(var child : children()) {
			var childContext = context.withArgumentName(child.name());
			base.addChild(child.build(childContext));
		}
		
		return base;
	}
	
	private boolean isConsole(CommandSender sender) {
		return sender instanceof ConsoleCommandSender || sender instanceof RemoteConsoleCommandSender;
	}
	
	private void createCommand(@NonNull ParseContext context, @Nullable Execution execution) {
		if(execution == null) {
			command = null;
		} else {
			var actualCommand = execution.parseExecution(context.withSection("executes"));
			command = ctx -> {
				try {
					checkAndSetCooldown(ctx.getSource());
					
					return actualCommand.run(ctx);
				} catch(CommandSyntaxException e) { // command blocks' "last output" only works sometimes
					if(ctx.getSource().getSender() instanceof BlockCommandSender blockSender) {
						var source = VanillaCommandWrapper.getListener(blockSender);
						
						source.sendFailure(net.minecraft.network.chat.Component.literal(e.getMessage()));
					}
					
					throw e;
				}
			};
		}
	}
	
	private @NonNull CommandNode<CommandSourceStack> createBase(@NonNull ParseContext context, @Nullable Command<CommandSourceStack> command, @Nullable Predicate<CommandSourceStack> finalRequirement) {
		if(this instanceof CustomCommand cmd)
			return new CustomCommandNode(cmd, command, finalRequirement);
		else if(component() instanceof ArgumentCommandComponent argumentComponent) {
			var suggestions = argumentComponent.suggestions();
			SuggestionProvider<CommandSourceStack> brigSuggestions = suggestions == null ? null : suggestions.parseSuggestions(context.withSection("suggests"));
			
			return new ArgumentCommandNode<>(name(), argumentComponent.argumentType(), command, finalRequirement, null, null, false, brigSuggestions);
		} else {
			return new LiteralCommandNode<>(name(), command, finalRequirement, null, null, false);
		}
	}
	
	private void checkAndSetCooldown(@NonNull CommandSourceStack source) throws CommandSyntaxException {
		var owner = CooldownOwner.of(source.getSender());
		
		if(owner == null)
			return;
		
		var lastExecutionTime = getLastExecutionTime(owner);
		
		if(lastExecutionTime != null && !lastExecutionTime.isExpired())
			throw Arg.simpleException(lastExecutionTime.formatCooldownMessage());
		
		setLastExecutionTimeToNext(owner);
	}
	
	@Override
	public String toString() {
		return "CommandSection[" +
		  "root=" + root + ", " +
		  "name=" + name + ", " +
		  "aliases=" + aliases + ", " +
		  "description=" + description + ", " +
		  "permission=" + permission + ", " +
		  "consoleOnly=" + consoleOnly + ", " +
		  "cooldown=" + cooldown + ", " +
		  "enabled=" + enabled + ", " +
		  "component=" + component + ", " +
		  "children=" + childrenToString() + ']';
	}
	
	private String toStringAsChild() {
		return "CommandSection[" +
		  "name=" + name + ", " +
		  "aliases=" + aliases + ", " +
		  "description=" + description + ", " +
		  "permission=" + permission + ", " +
		  "consoleOnly=" + consoleOnly + ", " +
		  "cooldown=" + cooldown + ", " +
		  "enabled=" + enabled + ", " +
		  "component=" + component + ", " +
		  "children=" + childrenToString() + ']';
	}
	
	protected String childrenToString() {
		return children.stream().map(CommandSection::toStringAsChild).toList().toString();
	}
	
	@Override
	public @NonNull Component asComponent() {
		return shortPathComponent();
	}
}

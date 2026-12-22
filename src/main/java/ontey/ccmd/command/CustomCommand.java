package ontey.ccmd.command;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NonNull;
import lombok.experimental.Accessors;
import ontey.ccmd.command.component.LiteralCommandComponent;
import ontey.ccmd.command.config.CustomCommandConfig;
import ontey.ccmd.command.context.ParseContext;

import java.io.File;

@Getter
@Accessors(fluent = true)
@EqualsAndHashCode(callSuper = true)
public final class CustomCommand extends CommandSection {
	
	private final @NonNull File file;
	
	public CustomCommand(@NonNull CustomCommandConfig values, @NonNull LiteralCommandComponent component, @NonNull File file) {
		super(values, component);
		this.file = file;
	}
	
	@Override
	public @NonNull CustomCommandNode build(@NonNull ParseContext context) {
		return (CustomCommandNode) super.build(context);
	}
	
	@Override
	public String toString() {
		return "CustomCommand[" +
		  "name=" + name + ", " +
		  "aliases=" + aliases + ", " +
		  "description=" + description + ", " +
		  "permission=" + permission + ", " +
		  "consoleOnly=" + consoleOnly + ", " +
		  "cooldown=" + cooldown + ", " +
		  "enabled=" + enabled + ", " +
		  "component=" + component + ", " +
		  "file=" + file.getAbsolutePath() + ", " +
		  "children=" + childrenToString() + ']';
	}
}

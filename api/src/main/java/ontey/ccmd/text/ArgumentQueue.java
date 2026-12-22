package ontey.ccmd.text;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NonNull;
import lombok.ToString;
import lombok.experimental.Accessors;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;

@EqualsAndHashCode
@ToString
public class ArgumentQueue {
	
	@NonNull
	private final String placeholderName;
	
	@Unmodifiable
	@Getter
	@Accessors(fluent = true)
	private final List<String> arguments;
	
	private int cursor = 0;
	
	@ApiStatus.Internal
	ArgumentQueue(@NonNull String placeholderName, @NonNull List<@NonNull String> arguments) {
		this.placeholderName = placeholderName;
		this.arguments = List.copyOf(arguments);
	}
	
	public boolean hasNext() {
		return cursor < arguments.size();
	}
	
	@NonNull
	public String pop() throws ArgumentException {
		return pop("Missing argument(s) in placeholder '%name%'");
	}
	
	@NonNull
	public String pop(@NonNull String message) throws ArgumentException {
		if(!hasNext())
			throw new ArgumentException(message
			  .replace("%cursor%", String.valueOf(cursor))
			  .replace("%argument-length%", String.valueOf(arguments.size()))
			  .replace("%name%", placeholderName));
		
		return arguments.get(cursor++);
	}
	
	@Nullable
	public String popOrNull() {
		if(!hasNext())
			return null;
		
		return arguments.get(cursor++);
	}
	
	public String peek() {
		if(!hasNext())
			return null;
		
		return arguments.get(cursor);
	}
	
	public void revert() {
		cursor = 0;
	}
	
	public void requireNoTrailingArguments() throws ArgumentException {
		if(hasNext())
			throw new ArgumentException("Trailing argument(s) in placeholder '" + placeholderName + "'");
	}
}

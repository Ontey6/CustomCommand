package ontey.ccmd.text;

import lombok.NonNull;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public record Placeholder(@NonNull @Pattern String name, @NonNull PlaceholderFormat format, @NonNull PlaceholderResolver resolver) {
	
	public Placeholder {
		for(char c : name.toCharArray())
			if(!isAllowedInName(c))
				throw new IllegalArgumentException("Disallowed character '" + c + "' in placeholder name '" + name + "'");
	}
	
	public String resolve(@NonNull List<@NonNull String> arguments) throws ArgumentException {
		var queue = new ArgumentQueue(name, arguments);
		var resolved = resolver.resolve(queue);
		queue.requireNoTrailingArguments();
		
		return resolved;
	}
	
	private boolean isAllowedInName(char c) {
		return
		  (c >= '0' && c <= '9')
			 || (c >= 'a' && c <= 'z')
			 || (c >= 'A' && c <= 'Z')
			 || c == '_'
			 || c == '-';
	}
	
	@Override
	public @NotNull String toString() {
		return "Placeholder[name=" + name + ", format=" + format + "]";
	}
	
	public boolean isSimilar(@Nullable Placeholder o) {
		return o != null
		  && this.name.equals(o.name)
		  && this.format.equals(o.format);
	}
	
	@org.intellij.lang.annotations.Pattern("[0-9a-zA-Z_-]+")
	public @interface Pattern { }
}

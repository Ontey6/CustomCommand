package ontey.ccmd.text;

import lombok.NonNull;
import org.jetbrains.annotations.ApiStatus;

@FunctionalInterface
public interface PlaceholderResolver {
	
	@ApiStatus.OverrideOnly
	String resolve(@NonNull ArgumentQueue arguments) throws ArgumentException;
}

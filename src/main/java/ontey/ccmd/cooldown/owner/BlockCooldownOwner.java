package ontey.ccmd.cooldown.owner;

import lombok.NonNull;
import net.kyori.adventure.key.Key;

import java.util.Map;

/// A [CooldownOwner] that wraps the location of a command block

public record BlockCooldownOwner(@NonNull Key worldKey, int x, int y, int z) implements CooldownOwner {
	
	@Override
	public @NonNull String displayName() {
		return toString();
	}
	
	@Override
	public @NonNull Map<String, Object> serializeExtraData() {
		return Map.of(
		  "world", worldKey.asString(),
		  "x", x,
		  "y", y,
		  "z", z
		);
	}
	
	@Override
	public @NonNull String type() {
		return "block";
	}
}

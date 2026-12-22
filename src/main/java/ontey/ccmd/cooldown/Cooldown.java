package ontey.ccmd.cooldown;

import lombok.NonNull;
import ontey.ccmd.command.CommandSection;
import ontey.ccmd.cooldown.message.CooldownMessage;

import java.time.Duration;

/// A [CommandSection]'s stored cooldown
///
/// @param duration The duration this cooldown applies for
/// @param rawDuration The string representation used for serialization
/// @param message The message displayed when the command is run but on cooldown

public record Cooldown(@NonNull Duration duration, @NonNull String rawDuration, @NonNull CooldownMessage message) {
	
	public static final Cooldown ZERO = new Cooldown(Duration.ZERO, "0s", CooldownMessage.DEFAULT_COOLDOWN_MESSAGE);
	
	public boolean isZero() {
		return duration.isZero();
	}
	
	public static Cooldown zero(CooldownMessage message) {
		return new Cooldown(Duration.ZERO, "0s", message);
	}
}

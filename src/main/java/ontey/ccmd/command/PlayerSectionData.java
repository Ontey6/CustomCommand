package ontey.ccmd.command;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

@AllArgsConstructor
@Getter
@Setter
@Accessors(fluent = true)
@EqualsAndHashCode
public final class PlayerSectionData {
	
	private boolean ignoreNextCooldown;
	
	private boolean ignoreCooldowns;
}

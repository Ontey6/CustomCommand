package ontey.ccmd.cooldown.execution;

import lombok.NonNull;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.function.Supplier;

record TemporaryCooldownlessExecutionTime(
  @NonNull Supplier<@Nullable ExecutionTime> convert) implements CooldownlessExecutionTime {
	
	@Override
	public @NonNull String identifier() {
		return "temporary";
	}
	
	@Override
	public boolean isPermanent() {
		return false;
	}
	
	@Override
	public @NotNull Map<String, Object> serialize() {
		var converted = convert.get();
		
		if(converted == null)
			return Map.of("type", type());
		
		return Map.of(
		  "type", type(),
		  "convert", converted.serialize()
		);
	}
	
	@Override
	public @Nullable ExecutionTime createNext() {
		return convert.get();
	}
}

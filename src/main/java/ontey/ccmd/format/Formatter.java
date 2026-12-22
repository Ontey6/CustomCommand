package ontey.ccmd.format;

import io.github.miniplaceholders.api.MiniPlaceholders;
import lombok.NonNull;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import ontey.ccmd.Main;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

public final class Formatter {
	
	@NonNull
	public static Component format(@NonNull String input, @NonNull Audience audience) {
		if(Main.isPlaceholderApiEnabled())
			input = PlaceholderAPI.setPlaceholders(audience instanceof OfflinePlayer player ? player : null, input);
		
		Component component;
		
		if(Main.isMiniPlaceholdersEnabled())
			component = MiniMessage.miniMessage().deserialize(input, audience, MiniPlaceholders.globalPlaceholders(), MiniPlaceholders.audiencePlaceholders());
		else
			component = MiniMessage.miniMessage().deserialize(input);
		
		return component;
	}
	
	@NonNull
	public static Component format(@NonNull String input) {
		if(Main.isPlaceholderApiEnabled())
			input = PlaceholderAPI.setPlaceholders(null, input);
		
		Component component;
		
		if(Main.isMiniPlaceholdersEnabled())
			component = MiniMessage.miniMessage().deserialize(input, MiniPlaceholders.globalPlaceholders());
		else
			component = MiniMessage.miniMessage().deserialize(input);
		
		return component;
	}
}

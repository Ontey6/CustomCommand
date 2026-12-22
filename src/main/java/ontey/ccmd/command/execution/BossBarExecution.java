package ontey.ccmd.command.execution;

import com.mojang.brigadier.Command;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import lombok.*;
import lombok.experimental.Accessors;
import net.kyori.adventure.bossbar.BossBar;
import ontey.api.command.argument.Arg;
import ontey.ccmd.command.context.ParseContext;
import ontey.ccmd.format.Formatter;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static ontey.api.command.Command.SUCCESS;
import static ontey.ccmd.Main.plugin;
import static ontey.ccmd.shared.SharedConstants.logger;

@RequiredArgsConstructor
@Getter
@Accessors(fluent = true)
@EqualsAndHashCode
@ToString
public final class BossBarExecution implements Execution {
	
	@EqualsAndHashCode.Exclude
	@ToString.Exclude
	private final Map<UUID, BossBar> timedBossBars = new ConcurrentHashMap<>();
	
	private final @NonNull String name;
	
	private final float progress;
	
	private final BossBar.@NonNull Color color;
	
	private final BossBar.@NonNull Overlay overlay;
	
	private final @NonNull Set<BossBar.@NonNull Flag> flags;
	
	private final long stayTicks;
	
	private final boolean broadcast;
	
	@Override
	public @NonNull Command<CommandSourceStack> parseExecution(@NonNull ParseContext context) {
		return ctx -> {
			if(broadcast) {
				for(var player : Bukkit.getOnlinePlayers())
					showToPlayer(player);
			} else {
				if(!(ctx.getSource().getExecutor() instanceof Player player))
					throw Arg.simpleException("Can't show boss bar to non-player entity or console");
				
				showToPlayer(player);
			}
			
			return SUCCESS;
		};
	}
	
	private void showToPlayer(Player player) {
		if(isAlreadyShowingTo(player))
			return;
		
		var name = Formatter.format(this.name, player);
		var bossBar = BossBar.bossBar(name, progress, color, overlay, flags);
		
		showBossBar(player, bossBar);
		
		if(stayTicks != -1L)
			player.getScheduler().runDelayed(plugin, _ -> hideBossBar(player, bossBar), () -> hideBossBar(player, bossBar), stayTicks);
	}
	
	private boolean isAlreadyShowingTo(Player player) {
		return timedBossBars.containsKey(player.getUniqueId());
	}
	
	private void showBossBar(Player player, BossBar bossBar) {
		if(isAlreadyShowingTo(player))
			return;
		
		player.showBossBar(bossBar);
		timedBossBars.put(player.getUniqueId(), bossBar);
	}
	
	private void hideBossBar(Player player, BossBar bossBar) {
		player.hideBossBar(bossBar);
		
		if(!isAlreadyShowingTo(player))
			return;
		
		timedBossBars.remove(player.getUniqueId());
	}
	
	@Override
	public @NotNull Map<String, Object> serialize() {
		return Map.of(
		  "type", "boss_bar",
		  "boss-bar", Map.of(
			 "name", name,
			 "progress", progress,
			 "color", color.toString(),
			 "overlay", overlay.toString(),
			 "flags", flags.stream().map(Enum::toString).toList(),
			 "stay-ticks", stayTicks,
			 "broadcast", broadcast
		  )
		);
	}
}

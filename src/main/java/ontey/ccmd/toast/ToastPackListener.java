package ontey.ccmd.toast;

import io.papermc.paper.event.connection.configuration.AsyncPlayerConnectionConfigureEvent;
import net.kyori.adventure.resource.ResourcePackCallback;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.concurrent.CompletableFuture;

public class ToastPackListener implements Listener {

	@EventHandler
	public void onPlayerConnectionConfigure(AsyncPlayerConnectionConfigureEvent event) {
		if(!ToastPackManager.isEnabled())
			return;
		
		var connection = event.getConnection();
		
		var packRequest = ToastPackManager.packRequest();
		
		if(packRequest == null)
			throw new IllegalStateException("Toast pack enabled but pack request null in code");
		
		CompletableFuture<Boolean> future = new CompletableFuture<>();
		
		connection.getAudience().sendResourcePacks(packRequest.callback(ResourcePackCallback.onTerminal((_, _) -> future.complete(true), (_, _) -> future.complete(false))));
		
		future.join();
	}
}

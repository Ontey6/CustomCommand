package ontey.ccmd;

import de.empireblocks.updaterapi.UpdaterAPI;
import fyi.pauli.opentoast.ToastProvider;
import ontey.api.plugin.OnteyPlugin;
import ontey.ccmd.cooldown.CooldownManager;
import ontey.ccmd.text.Placeholder;
import ontey.ccmd.text.PlaceholderFormat;
import ontey.ccmd.text.PlaceholderReplacer;
import ontey.ccmd.text.PlaceholderResolver;
import ontey.ccmd.toast.ToastPackListener;
import ontey.ccmd.toast.ToastPackManager;
import ontey.ccmd.toast.ToastProviderType;
import ontey.ccmd.updater.Updater;
import org.bstats.bukkit.Metrics;

import java.util.List;

import static ontey.ccmd.shared.SharedConstants.config;
import static ontey.ccmd.shared.SharedConstants.toastProvider;

public final class Main extends OnteyPlugin {
	
	public static int BSTATS_METRICS_ID = 33295;
	
	public UpdaterAPI updater;
	
	public static Main plugin;
	
	public Main() {
		plugin = this;
		
		//updater = UpdaterAPI.builder(getVersion(), "Ontey/CustomCommand Updater")
		//  .acceptedTypes()
		//  .detectMinecraftVersion().build()
	}
	
	public static boolean isPlaceholderApiEnabled() {
		return getPluginManager().isPluginEnabled("PlaceholderAPI");
	}
	
	public static boolean isMiniPlaceholdersEnabled() {
		return getPluginManager().isPluginEnabled("MiniPlaceholders");
	}
	
	@Override
	public void onLoad() {
		CooldownManager.loadCooldowns();
		toastProvider = selectToastProvider();
	}
	
	@Override
	public void onEnable() {
		load();
		
		if(config.getBoolean("updater.check-for-updates"))
			Updater.checkForUpdates();
		
		new Metrics(this, BSTATS_METRICS_ID);
		
		ToastPackManager.startPackServer();
		registerListener(new ToastPackListener());
	}
	
	@Override
	public void onDisable() {
		ToastPackManager.stopPackServer();
		CooldownManager.saveCooldowns();
	}
	
	private ToastProvider selectToastProvider() {
		var provider = config.getEnum("toast.provider", ToastProviderType.class);
		
		if(provider == null)
			throw new IllegalArgumentException("Unknown toast provider specified");
		
		return provider.toastProvider();
	}
}

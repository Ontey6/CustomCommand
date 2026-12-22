package ontey.ccmd.shared;

import io.papermc.paper.ServerBuildInfo;
import io.papermc.paper.plugin.configuration.PluginMeta;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import ontey.api.config.yaml.file.YamlFile;
import ontey.api.filelog.FileLog;
import fyi.pauli.opentoast.ToastProvider;
import ontey.ccmd.config.CustomCommandConfig;

import java.nio.file.Path;

public class SharedConstants {
	
	public static PluginMeta pluginMeta;
	
	public static ComponentLogger logger;
	
	public static Path dataDirectory;
	
	public static Path pluginsDirectory;
	
	public static FileLog fileLog;
	
	public static CustomCommandConfig config;
	
	public static YamlFile cooldownStorage;
	
	public static ToastProvider toastProvider;
	
	public static boolean isFolia() {
		return ServerBuildInfo.buildInfo().isBrandCompatible(Key.key("papermc", "folia"));
	}
}

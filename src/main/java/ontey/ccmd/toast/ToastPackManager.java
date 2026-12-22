package ontey.ccmd.toast;

import com.sun.net.httpserver.HttpServer;
import fyi.pauli.opentoast.ToastPack;
import lombok.Getter;
import lombok.experimental.Accessors;
import net.kyori.adventure.resource.ResourcePackRequest;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;

import static ontey.ccmd.shared.SharedConstants.*;

public final class ToastPackManager {
	
	@Nullable
	@Getter
	@Accessors(fluent = true)
	private static HttpServer server;
	
	@Nullable
	@Getter
	@Accessors(fluent = true)
	private static ResourcePackRequest packRequest;
	
	private ToastPackManager() {
	
	}
	
	public static boolean isEnabled() {
		return config.getBoolean("toast.self-host.enabled");
	}
	
	public static void startPackServer() {
		if(!isEnabled())
			return;
		
		logger.info("Preparing the toast resource pack; the first start per Minecraft version downloads the vanilla client for this.");
		var cache = dataDirectory.resolve("cache/vanilla");
		var pack = ToastPack.build(cache);
		
		if(!config.isSet("toast.self-host.port"))
			throw new IllegalArgumentException("No toast pack port specified");
		
		var packPort = config.getInt("toast.self-host.port");
		var packIP = config.getString("toast.self-host.ip");
		var packURL = "http://" + packIP + ":" + packPort + "/pack.zip";
		
		try {
			boolean required = config.getBoolean("toast.self-host.required", true);
			packRequest = pack.requestBuilder(new URI(packURL), required).build();
		} catch(URISyntaxException e) {
			throw new IllegalStateException("Syntax error in Toast pack URL", e);
		}
		
		try {
			server = HttpServer.create(new InetSocketAddress(packPort), 0);
		} catch(IOException e) {
			logger.error("Encountered an exception while starting toast pack server");
			fileLog.saveStackTrace(e);
			return;
		}
		
		server.createContext("/pack.zip", exchange -> {
			exchange.sendResponseHeaders(200, pack.getBytes().length);
			exchange.getResponseBody().write(pack.getBytes());
			exchange.close();
		});
		
		server.start();
	}
	
	public static void stopPackServer() {
		if(server != null) {
			server.stop(0);
			server = null;
			packRequest = null;
		}
	}
}

package ontey.ccmd.config;

import lombok.NonNull;
import ontey.api.config.yaml.file.YamlFile;

import java.io.IOException;
import java.nio.file.Path;

public class CustomCommandConfig extends YamlFile {
	
	public CustomCommandConfig(@NonNull Path dataDirectory) throws IOException {
		super(dataDirectory.resolve("config.yml").toFile());
		
		load();
	}
}

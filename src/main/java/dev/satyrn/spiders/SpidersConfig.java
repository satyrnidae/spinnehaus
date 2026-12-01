// Mod options. The file config/spiders.json holds them. The server reads it once at start.
package dev.satyrn.spiders;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class SpidersConfig {
	/** If true, a spider does not cling to walls where rain falls. */
	public static boolean preventClimbingInRain = true;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private SpidersConfig() {
	}

	private static final class Data {
		boolean preventClimbingInRain = true;
	}

	public static void load() {
		Path file = FabricLoader.getInstance().getConfigDir().resolve("spiders.json");
		try {
			if (Files.exists(file)) {
				Data data = GSON.fromJson(Files.readString(file), Data.class);
				if (data != null) {
					preventClimbingInRain = data.preventClimbingInRain;
				}
			} else {
				Data data = new Data();
				Files.writeString(file, GSON.toJson(data));
			}
		} catch (IOException | RuntimeException e) {
			// Keep the defaults if the file is unreadable.
		}
	}
}

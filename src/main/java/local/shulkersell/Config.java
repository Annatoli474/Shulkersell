package local.shulkersell;

import com.google.gson.Gson;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.Files;
import java.nio.file.Path;

public class Config {
    public boolean autoInsert = true, sellEmpty = true, sellFilled = true;
    public boolean autoSell = false, confirm = true, filledConfirmed = false;
    public int threshold = 10;

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("shulkersell.json");

    static Config load() {
        try {
            if (Files.exists(FILE)) {
                Config c = new Gson().fromJson(Files.readString(FILE), Config.class);
                if (c != null) return c;
            }
        } catch (Exception e) {
            System.err.println("[shulkersell] Config: " + e);
        }
        return new Config();
    }

    void save() {
        try {
            Files.writeString(FILE, new Gson().toJson(this));
        } catch (Exception e) {
            System.err.println("[shulkersell] Config: " + e);
        }
    }
}

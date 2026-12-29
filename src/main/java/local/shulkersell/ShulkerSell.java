package local.shulkersell;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import java.util.Locale;

public class ShulkerSell implements ClientModInitializer {
    private Session session;

    @Override
    public void onInitializeClient() {
        Config config = Config.load();
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof AbstractContainerScreen<?> container)) return;
            if (!screen.getTitle().getString().toLowerCase(Locale.ROOT).contains("sell items")) return;
            if (session == null || session.screen != container) session = new Session(container, config);
            Session current = session;
            current.addWidgets(Screens.getWidgets(screen), width, height);
            ScreenEvents.afterTick(screen).register(s -> current.tick());
            ScreenEvents.remove(screen).register(s -> current.closed());
        });
    }
}

package local.shulkersell;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

class Session {
    private enum State { START, IDLE, INSERT, CHECK_TOTAL, CONFIRM, SOLD }
    private static final int TOP = 36;
    private static String result = "–";

    final AbstractContainerScreen<?> screen;
    private final Config config;
    private final List<Runnable> labels = new ArrayList<>();
    private State state;
    private int wait = 2, lastLeft = -1, timeout, selling, sold;
    private boolean approved; // in diesem Menü schon bestätigt
    private String total = "?";

    Session(AbstractContainerScreen<?> screen, Config config) {
        this.screen = screen;
        this.config = config;
        state = config.autoInsert ? State.START : State.IDLE;
    }

    // ---------- Menü links ----------
    private int x, y, w;

    void addWidgets(List<AbstractWidget> widgets, int width, int height) {
        labels.clear();
        int left = (width - 176) / 2;
        w = Math.max(80, Math.min(130, left - 6));
        x = Math.max(2, left - w - 4);
        y = Math.max(2, (height - 204) / 2);
        toggle(widgets, "Auto-Einfügen", () -> config.autoInsert, () -> config.autoInsert = !config.autoInsert);
        toggle(widgets, "Leere", () -> config.sellEmpty, () -> config.sellEmpty = !config.sellEmpty);
        toggle(widgets, "Gefüllte", () -> config.sellFilled, () -> config.sellFilled = !config.sellFilled);
        toggle(widgets, "Auto-Verkauf", () -> config.autoSell, () -> config.autoSell = !config.autoSell);
        toggle(widgets, "Bestätigung", () -> config.confirm, () -> config.confirm = !config.confirm);
        row(widgets, () -> "Ab " + config.threshold + " Shulkern", () -> true, () -> {
            config.threshold = config.threshold >= 36 ? 1 : config.threshold >= 20 ? 36
                    : config.threshold >= 10 ? 20 : config.threshold >= 5 ? 10 : 5;
            config.save();
        });
        row(widgets, () -> "Jetzt einfügen", () -> state == State.IDLE, () -> { state = State.START; wait = 0; });
        row(widgets, () -> "Gefunden: " + count(false, false), () -> false, () -> {});
        row(widgets, () -> "Passend: " + (count(false, true) + count(true, true)), () -> false, () -> {});
        row(widgets, () -> "Total: " + total, () -> false, () -> {});
        row(widgets, () -> state == State.CONFIRM ? "BESTÄTIGEN (" + count(true, false) + ")" : "–",
                () -> state == State.CONFIRM, this::confirmed);
        row(widgets, () -> result, () -> false, () -> {});
        refresh();
    }

    private void toggle(List<AbstractWidget> widgets, String name, Supplier<Boolean> value, Runnable flip) {
        row(widgets, () -> name + ": " + (value.get() ? "AN" : "AUS"), () -> true, () -> {
            flip.run();
            approved = false;
            config.save();
            // Nach einer Änderung nie von selbst weiterverkaufen
            if (state != State.SOLD) state = State.IDLE;
        });
    }

    private void row(List<AbstractWidget> widgets, Supplier<String> text, Supplier<Boolean> active, Runnable click) {
        Button button = Button.builder(Component.literal(""), b -> { click.run(); refresh(); })
                .bounds(x, y, w, 16).build();
        y += 17;
        labels.add(() -> {
            button.setMessage(Component.literal(text.get()));
            button.active = active.get();
        });
        widgets.add(button);
    }

    private void refresh() {
        labels.forEach(Runnable::run);
    }

    // ---------- Shulker ----------
    private static boolean isShulker(ItemStack stack) {
        return !stack.isEmpty() && Block.byItem(stack.getItem()) instanceof ShulkerBoxBlock;
    }

    private boolean allowed(ItemStack stack) {
        boolean empty = stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
                .equals(ItemContainerContents.EMPTY);
        return isShulker(stack) && (empty ? config.sellEmpty : config.sellFilled);
    }

    /** top = oben im Verkaufsmenü, sonst im Inventar */
    private int count(boolean top, boolean onlyAllowed) {
        int n = 0;
        for (Slot slot : screen.getMenu().slots) {
            boolean inInventory = slot.container instanceof Inventory;
            if (top ? (inInventory || slot.index >= TOP) : !inInventory) continue;
            if (onlyAllowed ? allowed(slot.getItem()) : isShulker(slot.getItem())) n += slot.getItem().getCount();
        }
        return n;
    }

    /** Oben darf nichts anderes als passende Shulker liegen. */
    private boolean topIsSafe() {
        for (Slot slot : screen.getMenu().slots) {
            if (slot.container instanceof Inventory || slot.index >= TOP) continue;
            if (!slot.getItem().isEmpty() && !allowed(slot.getItem())) return false;
        }
        return screen.getMenu().getCarried().isEmpty();
    }

    private Slot hopper() {
        for (Slot slot : screen.getMenu().slots) {
            if (!(slot.container instanceof Inventory) && slot.index >= TOP && slot.getItem().is(Items.HOPPER)) return slot;
        }
        return null;
    }

    private String readTotal() {
        Slot hopper = hopper();
        if (hopper == null) return "?";
        ItemLore lore = hopper.getItem().get(DataComponents.LORE);
        if (lore == null) return "?";
        boolean found = false;
        for (Component line : lore.lines()) {
            String text = line.getString();
            if (found) {
                String value = text.replaceAll("^[^0-9$]+", "").trim();
                return value.isEmpty() ? "?" : value;
            }
            if (text.contains("Total")) found = true;
        }
        return "?";
    }

    private static boolean positive(String value) {
        return value.matches(".*[1-9].*");
    }

    private void click(int slot, ContainerInput type) {
        Minecraft mc = Minecraft.getInstance();
        AbstractContainerMenu menu = screen.getMenu();
        mc.gameMode.handleContainerInput(menu.containerId, slot, 0, type, mc.player);
    }

    private void stop(String message) {
        result = message;
        state = State.IDLE;
    }

    // ---------- Ablauf ----------
    void tick() {
        total = readTotal();
        refresh();
        if (wait > 0) { wait--; return; }
        switch (state) {
            case START -> {
                if (hopper() == null) stop("Kein Trichter");
                else if (!screen.getMenu().getCarried().isEmpty()) stop("Cursor nicht leer");
                else { result = "–"; lastLeft = -1; state = State.INSERT; }
            }
            case INSERT -> insert();
            case CHECK_TOTAL -> {
                // nur so lange warten, bis Total da ist
                if (config.autoSell && !positive(total) && --timeout > 0) return;
                selling = count(true, false);
                if (selling == 0) state = State.IDLE;
                else if (!config.autoSell) stop("Selbst verkaufen");
                else if (!topIsSafe()) stop("Fremdes Item oben");
                else if (!positive(total)) stop("Total 0/unklar");
                else if (needsConfirm()) state = State.CONFIRM;
                else sell();
            }
            default -> {
                if (state == State.SOLD) {
                    if (count(true, false) != 0 && --timeout > 0) return;
                    state = State.IDLE;
                    if (count(true, false) != 0) { result = "Fehler: noch oben"; return; }
                    sold += selling;
                    result = "Verkauft: " + sold;
                    // Nächste Runde, falls noch Shulker im Inventar sind
                    if (config.autoInsert && count(false, true) > 0) {
                        state = State.START;
                        wait = 2;
                    }
                }
            }
        }
    }

    /** Klickt alle passenden Shulker im selben Tick. */
    private void insert() {
        int left = count(false, true);
        if (left > 0 && left != lastLeft) {
            lastLeft = left;
            timeout = 10;
            List<Slot> slots = screen.getMenu().slots;
            for (int i = 0; i < slots.size(); i++) {
                Slot slot = slots.get(i);
                if (slot.container instanceof Inventory && allowed(slot.getItem())) click(i, ContainerInput.QUICK_MOVE);
            }
            wait = 2;
            return;
        }
        if (left > 0) { // nichts hat sich bewegt
            if (--timeout > 0) return;
            if (count(true, false) == 0) { stop("Klick ohne Wirkung"); return; }
        }
        state = State.CHECK_TOTAL;
        timeout = 40;
        wait = 2;
    }

    private boolean needsConfirm() {
        boolean firstFilled = false;
        for (Slot slot : screen.getMenu().slots) {
            if (slot.container instanceof Inventory || slot.index >= TOP) continue;
            ItemStack s = slot.getItem();
            if (isShulker(s) && !config.filledConfirmed && !s.getOrDefault(DataComponents.CONTAINER,
                    ItemContainerContents.EMPTY).equals(ItemContainerContents.EMPTY)) firstFilled = true;
        }
        if (firstFilled) result = "Inhalt wird mitverkauft!";
        if (approved) return false;
        return firstFilled || (config.confirm && selling >= config.threshold);
    }

    private void confirmed() {
        selling = count(true, false);
        if (selling == 0 || !topIsSafe() || !positive(total)) { stop("Abgebrochen"); return; }
        approved = true;
        config.filledConfirmed = true;
        config.save();
        sell();
    }

    private void sell() {
        Slot hopper = hopper();
        if (hopper == null) { stop("Kein Trichter"); return; }
        result = "Geklickt: " + total;
        state = State.SOLD;
        timeout = 40;
        wait = 2;
        click(hopper.index, ContainerInput.PICKUP);
    }

    void closed() {
        state = State.IDLE;
    }
}

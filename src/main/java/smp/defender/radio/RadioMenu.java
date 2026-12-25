package smp.defender.radio;

import smp.defender.common.*;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.time.Duration;
import java.util.List;
import java.util.function.BiConsumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;

/** The radio you can click on, and the password boxes. */
final class RadioMenu implements Listener {
    private static final class Holder implements ScreenHolder {
        final EquipmentSlot hand; final RadioScreen.State state; Inventory inv;
        Holder(EquipmentSlot hand, RadioScreen.State state) { this.hand = hand; this.state = state; }
        @Override public Inventory getInventory() { return inv; }
    }

    private final DefenderRadio radio;
    private final RadioScreen screen = new RadioScreen();

    private final Screens screens;

    RadioMenu(DefenderRadio radio, Screens screens) { this.radio = radio; this.screens = screens; }

    void open(Player p, EquipmentSlot hand) {
        int c = radio.channel(p.getInventory().getItem(hand));
        if (c == 0) return;
        Holder h = new Holder(hand, radio.stateFor(p, c));
        h.inv = radio.getServer().createInventory(h, 54, screen.draw(h.state));
        screens.show(p, h.inv);
    }

    /** Redraws open radios when something on the screen changed. */
    void refresh() {
        for (Player p : radio.getServer().getOnlinePlayers()) {
            if (!(p.getOpenInventory().getTopInventory().getHolder(false) instanceof Holder h)) continue;
            int c = radio.channel(p.getInventory().getItem(h.hand));
            if (c == 0) p.closeInventory();
            else if (!radio.stateFor(p, c).equals(h.state)) open(p, h.hand);
        }
    }

    @EventHandler public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClick() == ClickType.DOUBLE_CLICK) return;
        int slot = e.getRawSlot(), row = slot / 9 - 3, col = slot % 9;
        if (slot < 27 || slot >= 54) return;
        later(() -> press(p, h.hand, row, col));
    }

    private void later(Runnable r) { radio.getServer().getScheduler().runTask(radio, r); }

    private void press(Player p, EquipmentSlot hand, int row, int col) {
        int c = radio.channel(p.getInventory().getItem(hand));
        if (c == 0 || !p.isOnline()) return;
        Screens.click(p);
        if (col >= 3 && col <= 5) {
            int to = row * 3 + col - 2;
            if (radio.locks().allowed(p.getUniqueId(), to)) radio.tune(p, hand, to); else { askPassword(p, hand, to, false); return; }
        } else if (row == 0) {
            radio.tune(p, hand, radio.step(p, c, col < 3 ? -1 : 1));
        } else if (col > 5) {
            radio.toggleMute(p);
        } else if (!radio.locks().locked(c)) {
            if (c == 1) p.sendActionBar(Component.text("Channel 1 always stays open. Pick another one to lock.", NamedTextColor.RED));
            else { newPassword(p, hand, c, false); return; }
        } else if (radio.canUnlock(p, c)) {
            radio.locks().unlock(c);
            radio.refreshMembers();
            p.sendActionBar(Component.text("Channel " + c + " is open again", NamedTextColor.GREEN));
        } else if (!radio.locks().allowed(p.getUniqueId(), c)) { askPassword(p, hand, c, false); return;
        } else p.sendActionBar(Component.text("Only the player who locked it can unlock it", NamedTextColor.RED));
        refresh();
    }

    private void newPassword(Player p, EquipmentSlot hand, int c, boolean retry) {
        box(p, hand, "Lock channel " + c, retry ? "The password can't be empty!" : "Choose a password. Don't use a real one!", retry, "Lock", (q, pw) -> {
            if (pw.isEmpty()) { newPassword(q, hand, c, true); return; }
            if (radio.locks().locked(c)) q.sendActionBar(Component.text("Someone already locked channel " + c, NamedTextColor.RED));
            else {
                radio.locks().lock(c, q.getUniqueId(), pw);
                radio.refreshMembers();
                q.sendActionBar(Component.text("Channel " + c + " is locked", NamedTextColor.GOLD));
            }
            open(q, hand);
        });
    }

    private void askPassword(Player p, EquipmentSlot hand, int c, boolean wrong) {
        box(p, hand, "Channel " + c + " is locked", wrong ? "Wrong password! Try again." : "Type the password to join", wrong, "Unlock", (q, pw) -> {
            if (!radio.locks().enter(c, q.getUniqueId(), pw)) { askPassword(q, hand, c, true); return; }
            radio.tune(q, hand, c);
            open(q, hand);
        });
    }

    private void box(Player p, EquipmentSlot hand, String title, String message, boolean bad, String yes, BiConsumer<Player, String> done) {
        var once = ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(10)).build();
        ActionButton ok = ActionButton.builder(Component.text(yes)).width(100).action(DialogAction.customClick((view, who) -> {
            String typed = view.getText("password");
            if (who instanceof Player q) later(() -> { if (q.isOnline()) done.accept(q, typed == null ? "" : typed.trim()); });
        }, once)).build();
        ActionButton cancel = ActionButton.builder(Component.text("Cancel")).width(100).action(DialogAction.customClick((view, who) -> {
            if (who instanceof Player q) later(() -> { if (q.isOnline()) open(q, hand); });
        }, once)).build();
        Dialog dialog = Dialog.create(f -> f.empty()
            .base(DialogBase.builder(Component.text(title, NamedTextColor.GOLD)).canCloseWithEscape(true)
                .body(List.of(DialogBody.plainMessage(Component.text(message, bad ? NamedTextColor.RED : NamedTextColor.WHITE))))
                .inputs(List.of(DialogInput.text("password", Component.text("Password")).maxLength(24).width(200).build())).build())
            .type(DialogType.confirmation(ok, cancel)));
        p.closeInventory();
        p.showDialog(dialog);
    }
}

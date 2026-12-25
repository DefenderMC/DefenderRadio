package smp.defender.radio;

import smp.defender.common.*;
import java.util.*;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;

/** Builds the chest title that draws the radio, using the glyphs from the resource pack. */
final class RadioScreen extends Canvas {
    record Person(String name, boolean talking, boolean voice) {}
    record State(int channel, boolean allowed, boolean locked, boolean canUnlock, boolean muted, Set<Integer> locks, List<Person> people) {}

    private static final Key UI = Key.key("stalin", "radio_ui"), BIG = Key.key("stalin", "radio_big");
    private static final Key[] LINES = {Key.key("stalin", "radio_l1"), Key.key("stalin", "radio_l2"), Key.key("stalin", "radio_l3")};
    private static final TextColor WHITE = TextColor.color(0xFFFFFF), INK = TextColor.color(0x10280E),
        RED = TextColor.color(0xB01810), DIM = TextColor.color(0x4A8038);

    RadioScreen() { super("/screen.properties", UI); }

    Component draw(State s) {
        begin();
        art("bg", 0, WHITE);
        art("key" + s.channel(), 61 + (s.channel() - 1) % 3 * 18, WHITE);
        for (int c : s.locks()) art("lock" + ((c - 1) / 3 + 1), 61 + (c - 1) % 3 * 18 + 11, WHITE);
        if (s.locked()) art(s.canUnlock() ? "unlock" : "locked", 7, WHITE);
        if (s.muted()) art("unmute", 115, WHITE);
        text("CH " + s.channel(), 14, -1, INK);
        if (s.muted()) text("MUTED", 90, -1, RED);
        else art("bars" + Math.min(4, s.people().size()), 139, WHITE);
        if (!s.allowed()) {
            text("LOCKED", 14, 0, RED);
            text("Click " + s.channel() + " to type", 14, 1, INK);
            text("the password", 14, 2, INK);
        } else if (s.people().isEmpty()) {
            text("Nobody else here", 14, 0, DIM);
        } else {
            int n = s.people().size();
            for (int i = 0; i < Math.min(3, n); i++) {
                if (i == 2 && n > 3) { text("+" + (n - 2) + " more", 21, i, DIM); break; }
                Person p = s.people().get(i);
                art("dot" + (i + 1), 14, p.talking() ? RED : p.voice() ? INK : DIM);
                text(p.name(), 22, i, p.voice() ? INK : DIM);
                String tag = p.talking() ? "TALKING" : p.voice() ? "" : "no mic";
                if (!tag.isEmpty()) text(tag, 163 - width(tag, 1), i, p.talking() ? RED : DIM);
            }
        }
        return end();
    }

    private void text(String s, int x, int line, TextColor color) { text(s, x, line < 0 ? BIG : LINES[line], line < 0 ? 2 : 1, color); }
}

package smp.defender.radio;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.bukkit.configuration.file.YamlConfiguration;

/** Password-locked channels, kept in locks.yml. Only a hash of each password is saved. */
final class Locks {
    private record Lock(UUID by, String salt, String hash, Set<UUID> in) {}
    private final Map<Integer, Lock> locks = new TreeMap<>();
    private final DefenderRadio radio;
    private final File file;

    Locks(DefenderRadio radio) {
        this.radio = radio;
        file = new File(radio.getDataFolder(), "locks.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String k : y.getKeys(false)) {
            try {
                Set<UUID> in = new HashSet<>();
                for (String id : y.getStringList(k + ".in")) in.add(UUID.fromString(id));
                locks.put(Integer.parseInt(k), new Lock(UUID.fromString(y.getString(k + ".by", "")), y.getString(k + ".salt", ""), y.getString(k + ".hash", ""), in));
            } catch (IllegalArgumentException e) { radio.getLogger().warning("Skipped a broken lock in locks.yml: " + k); }
        }
    }

    Set<Integer> channels() { return Set.copyOf(locks.keySet()); }
    boolean locked(int c) { return locks.containsKey(c); }
    boolean allowed(UUID p, int c) { Lock l = locks.get(c); return l == null || l.in().contains(p); }
    boolean ownedBy(UUID p, int c) { Lock l = locks.get(c); return l != null && l.by().equals(p); }

    void lock(int c, UUID by, String password) {
        String salt = Long.toHexString(new SecureRandom().nextLong());
        locks.put(c, new Lock(by, salt, hash(salt, password), new HashSet<>(Set.of(by))));
        save();
    }

    void unlock(int c) { if (locks.remove(c) != null) save(); }

    /** Lets the player in when the password is right. */
    boolean enter(int c, UUID p, String password) {
        Lock l = locks.get(c);
        if (l == null) return true;
        if (!l.hash().equals(hash(l.salt(), password))) return false;
        l.in().add(p);
        save();
        return true;
    }

    private static String hash(String salt, String password) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((salt + ":" + password).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        locks.forEach((c, l) -> {
            y.set(c + ".by", l.by().toString()); y.set(c + ".salt", l.salt()); y.set(c + ".hash", l.hash());
            y.set(c + ".in", l.in().stream().map(UUID::toString).toList());
        });
        try { y.save(file); } catch (IOException e) { radio.getLogger().warning("Could not save locks.yml: " + e); }
    }
}

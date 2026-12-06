package dev.klosek.sectors.api;

import java.util.Locale;
import java.util.regex.Pattern;
import org.bukkit.plugin.Plugin;

/**
 * Names one plugin's player data, arrival action or channel on every sector, written {@code namespace:value}. Take the
 * namespace from your plugin with {@link #of}, so two plugins never share a key.
 *
 * @param namespace lowercase letters, digits, {@code .}, {@code _} and {@code -}
 * @param value the same characters and {@code /}
 */
public record SectorsKey(String namespace, String value) {
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9._-]+");
    private static final Pattern VALUE = Pattern.compile("[a-z0-9/._-]+");

    /** @throws IllegalArgumentException when a part is empty or holds another character */
    public SectorsKey {
        if (!NAMESPACE.matcher(namespace).matches()) {
            throw new IllegalArgumentException("invalid namespace '" + namespace + "'");
        }
        if (!VALUE.matcher(value).matches()) {
            throw new IllegalArgumentException("invalid key value '" + value + "'");
        }
    }

    /** A key in the namespace of {@code plugin}: its name in lowercase. */
    public static SectorsKey of(Plugin plugin, String value) {
        return new SectorsKey(plugin.getName().toLowerCase(Locale.ROOT), value);
    }

    /** {@code namespace:value} */
    @Override
    public String toString() {
        return namespace + ":" + value;
    }
}

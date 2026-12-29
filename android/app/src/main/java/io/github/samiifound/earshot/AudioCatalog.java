package io.github.samiifound.earshot;

import java.util.List;
import java.util.Locale;

/** Merge Android's media routes and bonded devices. Addresses stay on the native side. */
final class AudioCatalog {
    static final class Pair {
        final int key;
        final String address, name, alias;
        Pair(int key, String address, String name, String alias) {
            this.key = key;
            this.address = address;
            this.name = name;
            this.alias = alias;
        }
        String label() { return alias == null || alias.trim().isEmpty() ? name : alias; }
        boolean matches(String label) {
            return label != null && !label.trim().isEmpty()
                    && (label.equalsIgnoreCase(name) || label.equalsIgnoreCase(alias));
        }
    }

    static final class Route {
        final int id;
        final String address, name;
        Route(int id, String address, String name) {
            this.id = id;
            this.address = address;
            this.name = name;
        }
    }

    // Prefer native identities. A hidden address permits a unique name match only.
    static Pair match(Route route, List<Pair> paired) {
        Pair found = null;
        for (Pair pair : paired) {
            if (route.address != null) {
                if (route.address.equalsIgnoreCase(pair.address)) return pair;
            } else if (pair.matches(route.name)) {
                if (found != null) return null;
                found = pair;
            }
        }
        return found;
    }

    // Port IDs change on reconnect. Prefer the physical pair, keeping its
    // address in native preferences only. A redacted route may expose just a name.
    static String finishKey(Route route, List<Pair> paired) {
        Pair pair = match(route, paired);
        String address = pair == null ? route.address : pair.address;
        if (address != null) return "finish.device." + address.toUpperCase(Locale.ROOT);
        return "finish.name." + route.name.trim().toLowerCase(Locale.ROOT);
    }

    static boolean looksLikeAudio(String name) {
        if (name == null) return false;
        String s = name.toLowerCase(Locale.ROOT);
        return Models.candidate(name) || s.contains("buds") || s.contains("tws")
                || s.contains("airpods") || s.contains("earphone") || s.contains("headphone")
                || s.contains("headset") || s.contains("neckband") || s.contains("earpod")
                || s.contains("speaker") || s.contains("realme techlife studio");
    }

    static boolean watch(String name) {
        String s = Models.compact(name);
        return s.contains("watch") || s.contains("smartband") || s.startsWith("realmeband");
    }

    static String kind(String name) {
        String s = Models.compact(name);
        if (Protocol.proName(name)) return "air7pro";
        if (s.contains("neckband") || s.contains("budswireless")) return "neckband";
        if (s.contains("speaker")) return "speaker";
        if (s.contains("buds") || s.contains("pods") || s.contains("tws")) return "buds";
        return "headphones";
    }

    static int select(List<Route> routes, List<Pair> paired, String preferredAddress, int preferredId) {
        int fallback = -1;
        for (Route route : routes) {
            if (preferredAddress != null) {
                Pair match = match(route, paired);
                String address = match == null ? route.address : match.address;
                if (preferredAddress.equalsIgnoreCase(address)) return route.id;
            } else if (preferredId == route.id) return route.id;
            // Keep the current output while the user connects a saved device in Settings.
            if (fallback < 0 || route.id == preferredId
                    || (fallback != preferredId && Protocol.proName(route.name))) fallback = route.id;
        }
        return fallback;
    }

    private AudioCatalog() {}
}

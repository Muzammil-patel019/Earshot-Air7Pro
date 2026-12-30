package io.github.samiifound.earshot;

import java.util.Collections;
import java.util.UUID;

/** Restart and backup checks using the production text format. */
public final class HistoryChecks {
    static class Memory implements ListeningLog.Store {
        String data = "2026-12-28 0 0 120\nworn-2026-12-28 10 13\n";
        public String load() { return data; }
        public void save(String text) { data = text; }
    }
    public static void main(String[] args) {
        Memory store = new Memory();
        String first = UUID.randomUUID().toString(), second = UUID.randomUUID().toString();
        String date = "2026-12-30";
        ListeningLog log = new ListeningLog(store);
        assert log.lifetimeMinutes() == 2;
        assert log.pairMinutes("2026-12-28", first) == 0;
        log.add(10, "OFF", new Battery(), date, first);
        log = new ListeningLog(store);
        assert log.days().get(date)[2] == 10;
        assert log.pairMinutes(date, first) > 0 && log.pairMinutes(date, second) == 0;
        String backup = log.backup();
        log.add(50, "ANC_MAX", new Battery(), date, second);
        log.merge(ListeningLog.parseBackup(backup));
        log.merge(ListeningLog.parseBackup(backup));
        log = new ListeningLog(store);
        assert log.lifetimeMinutes() == 3;
        assert log.pairMinutes(date, second) == 50f/60;
        assert ListeningLog.minutesIn(Collections.singletonList(log.worn().get("2026-12-28"))) == 3;
        String saved = log.backup();
        store.data = "";
        ListeningLog fresh = new ListeningLog(store);
        fresh.merge(ListeningLog.parseBackup(saved));
        assert new ListeningLog(store).backup().equals(saved);
        for (String invalid : new String[]{"", saved.substring(0,saved.length()-1), saved.replace("120.0","900.0")}) {
            try { ListeningLog.parseBackup(invalid); throw new AssertionError(); }
            catch (IllegalArgumentException expected) {}
        }
        for (int i = 0; i < 405; i++)
            fresh.add(60,"OFF",new Battery(),java.time.LocalDate.of(2027,1,1).plusDays(i).toString(),first);
        assert new ListeningLog(store).lifetimeMinutes() == 408;
        assert fresh.days().size() == 400;
        System.out.println("Legacy history, restart, pair separation, backup, merge, corruption and retention passed");
    }
}

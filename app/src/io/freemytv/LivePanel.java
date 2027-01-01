package io.freemytv;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static io.freemytv.TvUi.MATCH;
import static io.freemytv.TvUi.WRAP;

/**
 * "Ao vivo" (a tab of Assistir): live TV from all your IPTV lists as one lineup (Lineup). Our groups on the left
 * (Favoritos, Jogos de hoje, Abertos, Esportes…), each channel once with the lists it's in, what's on now and its sources
 * on the right; each list's own categories are folded at the end. Channels in two columns; OK watches (the best source,
 * falling back to the others), holding OK opens ChannelMenu (source, favourite, mosaic). It doesn't take the focus when
 * built: the tab keeps it.
 */
final class LivePanel {
    final FrameLayout view;
    private final Activity a;
    private final TvUi ui;
    private final Iptv iptv;
    private Lineup lineup;
    private final TextView guideTitle, guideNow, guideSource, empty, screens;
    private String selection;               // FAV, a group, or "list:<id>:<category>"; null while searching
    private String query = "";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int generation;
    static final String FAV = "★ Favoritos";
    private final java.util.Set<Integer> opened = new java.util.HashSet<>();   // lists whose categories are unfolded
    private final EditText searchBox;
    private boolean alive = true;

    /** A line on the left: a group (its id is the selection it shows) or a list's title, which folds. */
    private static final class Entry {
        final String id, label, note;
        final Iptv.Source folds;
        Entry(String id, String label, String note, Iptv.Source folds) { this.id = id; this.label = label; this.note = note; this.folds = folds; }
    }

    private final List<Entry> entries = new ArrayList<>();
    private List<Lineup.Channel> channels = new ArrayList<>();
    private final Map<String, String> tests = new HashMap<>();   // channel → how fast it answered
    private final java.util.Set<String> favourites = new java.util.HashSet<>();
    private final Cells.Names names;
    private final Cells.Channels cells;
    final Grid rail, grid;

    LivePanel(Activity a, TvUi ui, String group, Runnable up) {
        this.a = a;
        this.ui = ui;
        iptv = Iptv.get(a);
        selection = group;
        view = new FrameLayout(a);
        LinearLayout body = ui.row();
        body.setGravity(Gravity.TOP);
        view.addView(body, new FrameLayout.LayoutParams(MATCH, MATCH));
        // How many screens each list allows and how many the provider sees in use (most refusals come from this).
        screens = ui.text("", 17, Ui.semibold, TvUi.ACCENT);
        for (Iptv.Source src : iptv.sources()) {
            Movies.get(a).run(() -> Iptv.check(src), s -> {
                if (s == null || s.maxConnections == 0) return;
                String t = (screens.getText().length() == 0 ? "Telas em uso: " : screens.getText() + "  ·  ") + s.name + " " + s.activeConnections + "/" + s.maxConnections;
                screens.setText(t);
            });
        }

        names = new Cells.Names(ui) {
            @Override public String name(int i) { return entries.get(i).label; }
            @Override String note(int i) { return entries.get(i).note; }
            @Override public void open(int i) {
                Entry e = entries.get(i);
                if (e.folds == null) { enter(); return; }
                if (!opened.remove(e.folds.id)) opened.add(e.folds.id);
                entries();
                rail.items(entries.size());
                rail.ready(i);
                pickSelection();
            }
            @Override public void focused(int i) {
                Entry e = entries.get(i);
                if (e.folds == null) select(e.id, 160);
            }
        };
        rail = names.grid = new Grid(ui, 1, 340, 52, 0, 8, names).pad(0, 6, 40);
        cells = new Cells.Channels(ui) {
            @Override Lineup.Channel channel(int i) { return channels.get(i); }
            @Override boolean favourite(Lineup.Channel ch) { return favourites.contains(ch.key); }
            @Override String tested(Lineup.Channel ch) { return tests.get(ch.key); }
            @Override public void open(int i) { if (!Lineup.notNow(a, channels.get(i))) watch(i, 0); }
            @Override public boolean hold(int i) { menu(); return true; }
            @Override public void focused(int i) { showGuide(channels.get(i)); }
        };
        grid = cells.grid = new Grid(ui, 2, 458, 92, 12, 12, cells).pad(4, 6, 40);
        searchBox = searchBox();
        rail.up = () -> searchBox.requestFocus();
        rail.right = this::enter;
        grid.left = rail::requestFocus;
        grid.up = up;

        LinearLayout left = ui.column();
        left.addView(searchBox, ui.margins(MATCH, ui.px(60), 0, 6, 0, 12));
        left.addView(rail, new LinearLayout.LayoutParams(MATCH, 0, 1));
        body.addView(left, ui.margins(ui.px(340), MATCH, 0, 0, 24, 0));
        body.addView(grid, new LinearLayout.LayoutParams(0, MATCH, 1));

        // What's on: lean, the channels get the room. The source and the rest are behind holding OK.
        LinearLayout guide = ui.column();
        guide.setPadding(ui.px(28), ui.px(28), ui.px(28), ui.px(28));
        guide.setBackground(TvUi.round(ui.panel, 26 * ui.k));
        guideTitle = ui.line("", 28, Ui.semibold, ui.ink, 2);
        guideNow = ui.text("Escolha um canal para ver o que está passando.", 20, Ui.medium, ui.dim);
        guideNow.setLineSpacing(ui.px(8), 1f);
        guideSource = ui.text("", 17, Ui.semibold, ui.dim);
        guide.addView(ui.text("AGORA NO CANAL", 15, Ui.semibold, ui.faint));
        guide.addView(guideTitle, ui.margins(MATCH, WRAP, 0, 12, 0, 0));
        guide.addView(guideNow, ui.margins(MATCH, WRAP, 0, 16, 0, 0));
        guide.addView(guideSource, ui.margins(MATCH, WRAP, 0, 22, 0, 0));
        TextView hold = ui.text("Segure OK num canal para escolher a fonte, favoritar ou pôr no mosaico.", 16, Ui.medium, ui.faint);
        if (Lite.on()) hold.setText("Segure OK num canal para escolher a fonte ou favoritar.");
        guide.addView(hold, ui.margins(MATCH, WRAP, 0, 18, 0, 0));
        guide.addView(screens, ui.margins(MATCH, WRAP, 0, 14, 0, 0));
        body.addView(guide, ui.margins(ui.px(420), WRAP, 24, 6, 0, 0));

        empty = ui.text("", 24, Ui.medium, ui.dim);
        empty.setGravity(Gravity.CENTER);
        view.addView(empty, new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER));
        build();
    }

    void destroy() { alive = false; handler.removeCallbacksAndMessages(null); }

    /** A list finished loading: the new lineup comes in, with the same group and channel selected. */
    void onIptv() {
        if (alive && (lineup == null || Lineup.ready(a) == null)) build();
    }

    private void build() {
        Lineup l = Lineup.ready(a);
        if (l == null) {
            if (lineup == null) empty.setText(iptv.loading() ? "Baixando os canais das suas listas…" : "Organizando os canais das suas listas…");
            Movies.get(a).run(() -> Lineup.get(a), done -> { if (alive && done != null && Lineup.ready(a) == done) show(done); });
            return;
        }
        show(l);
    }

    private void show(Lineup l) {
        lineup = l;
        if (l.all.isEmpty()) {
            empty.setText(iptv.loading() ? "Baixando os canais das suas listas…" : "Suas listas não trouxeram canais ao vivo.");
            return;
        }
        empty.setText("");
        readFavourites();
        if (selection == null && query.isEmpty()) selection = favourites.isEmpty() ? (l.groupNames().isEmpty() ? FAV : l.groupNames().get(0)) : FAV;
        entries();
        int at = Math.max(0, indexOf(selection));
        rail.items(entries.size());
        rail.ready(at);
        pickSelection();
        fill();
    }

    private void readFavourites() {
        favourites.clear();
        for (Lineup.Channel ch : lineup.favourites()) favourites.add(ch.key);
    }

    private void entries() {
        entries.clear();
        entries.add(new Entry(FAV, FAV, favourites.isEmpty() ? "" : String.valueOf(favourites.size()), null));
        for (String g : lineup.groupNames()) entries.add(new Entry(g, g, String.valueOf(lineup.group(g).size()), null));
        // Each list's own categories, folded (for whoever knows them).
        for (Iptv.Source s : iptv.sources()) {
            List<String> own = iptv.categories(s, "live");
            if (own.isEmpty()) continue;
            boolean open = opened.contains(s.id);
            entries.add(new Entry(null, (open ? "▾  " : "▸  ") + "Lista " + s.name, String.valueOf(own.size()), s));
            if (open) for (String n : own) entries.add(new Entry("list:" + s.id + ":" + n, "     " + Iptv.categoryLabel(n), "", null));
        }
        names.changed();
    }

    private int indexOf(String id) {
        for (int i = 0; id != null && i < entries.size(); i++) if (id.equals(entries.get(i).id)) return i;
        return -1;
    }

    private void pickSelection() {
        names.picked = indexOf(selection);
        rail.invalidate();
    }

    /** ▶ from the groups: the channels of the one selected (at once, if they were still on the way). */
    private void enter() {
        if (waiting) { handler.removeCallbacks(filling); fill(); }
        if (grid.count() > 0) grid.requestFocus();
    }

    /** Opens a group (from the search: "jogos de hoje" → Eventos do dia) and puts the selection on it. */
    void open(String group) {
        selection = group;
        query = "";
        if (lineup != null) show(lineup);
        rail.requestFocus();
    }

    /** Typed or said: searches the channels. */
    void search(String text) {
        searchBox.setText(text);
        searchBox.setSelection(text.length());
        handler.removeCallbacks(searchRun);
        query = text.trim();
        searchRun.run();
        if (grid.count() > 0) grid.requestFocus();
    }

    private EditText searchBox() {
        EditText search = new EditText(a);
        search.setSingleLine(true);
        search.setHint("Buscar canal");
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        search.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 21 * ui.k);
        search.setTypeface(Ui.medium);
        search.setPadding(ui.px(20), 0, ui.px(20), 0);
        GradientDrawable rest = TvUi.round(ui.chip, 14 * ui.k), on = TvUi.round(ui.focus, 14 * ui.k);
        Runnable paint = () -> {
            boolean f = search.isFocused();
            search.setBackground(f ? on : rest);
            search.setTextColor(f ? ui.focusText : ui.ink);
            search.setHintTextColor(f ? Ui.alpha(ui.focusText, 0.55f) : ui.dim);
        };
        paint.run();
        search.setOnFocusChangeListener((v, f) -> paint.run());
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int x, int y, int z) {}
            @Override public void onTextChanged(CharSequence c, int x, int y, int z) {}
            @Override public void afterTextChanged(android.text.Editable e) {
                handler.removeCallbacks(searchRun);
                query = e.toString().trim();
                handler.postDelayed(searchRun, 350);
            }
        });
        return search;
    }

    private final Runnable searchRun = () -> {
        if (query.length() < 2 || lineup == null) return;
        selection = null;
        pickSelection();
        fill();
    };

    private final Runnable filling = this::fill;
    private boolean waiting;   // a group was picked and its channels aren't on the right yet

    /** Shows a group, a moment after the arrows stop on it. */
    private void select(String id, int wait) {
        if (id.equals(selection)) return;
        selection = id;
        query = "";
        pickSelection();
        handler.removeCallbacks(filling);
        waiting = true;
        handler.postDelayed(filling, wait);
    }

    private List<Lineup.Channel> channelsOf() {
        if (lineup == null) return new ArrayList<>();
        if (selection == null) return lineup.search(query, 200);
        if (FAV.equals(selection)) return lineup.favourites();
        if (selection.startsWith("list:")) {
            String[] p = selection.split(":", 3);
            for (Iptv.Source s : iptv.sources()) if (String.valueOf(s.id).equals(p[1])) return lineup.of(iptv.category(s, "live", p[2]));
            return new ArrayList<>();
        }
        return lineup.group(selection);
    }

    private String title() {
        if (selection == null) return "Busca";
        if (selection.startsWith("list:")) return selection.split(":", 3)[2];
        return selection;
    }

    private String filled = "";   // what's on the right, to keep the place when it comes again

    private void fill() {
        waiting = false;
        String now = selection == null ? "?" + query : selection, had = filled.equals(now) && grid.at() < channels.size() ? channels.get(grid.at()).key : null;
        filled = now;
        boolean inside = grid.isFocused();
        channels = new ArrayList<>(channelsOf());
        cells.changed();
        if (channels.isEmpty()) {
            grid.items(0);
            empty.setText(selection == null ? "Nenhum canal com “" + query + "”." : FAV.equals(selection)
                    ? "Nenhum favorito ainda.\nSegure OK num canal para favoritar." : "Nenhum canal aqui.");
            if (inside) rail.requestFocus();
            return;
        }
        empty.setText("");
        if (Lineup.GAMES.equals(selection)) games(); else grid.items(channels.size());
        for (int i = 0; had != null && i < channels.size(); i++) if (channels.get(i).key.equals(had)) { grid.ready(i); break; }
    }

    /** Today's games, all of them, in sections: on now, later, finished. */
    private void games() {
        long now = System.currentTimeMillis();
        grid.clear();
        for (int i = 0; i < channels.size(); ) {
            int st = channels.get(i).state(now), n = i;
            while (n < channels.size() && channels.get(n).state(now) == st) n++;
            grid.section(st == Lineup.LIVE ? "Ao vivo agora" : st == Lineup.PRE ? "Mais tarde" : st == Lineup.ENDED ? "Encerrados há pouco" : "Canais de eventos",
                    String.valueOf(n - i), n - i);
            i = n;
        }
        grid.ready(0);
    }

    /** MENU: tests the channels on screen (how fast each one's best source answers) and writes it next to each one. */
    void test() {
        int from = Math.max(0, grid.at() - grid.at() % 2), n = Math.min(channels.size() - from, 12);
        if (n <= 0) return;
        TvUi.notice(a, "Testando " + n + " canais…", false);
        for (Lineup.Channel ch : new ArrayList<>(channels.subList(from, from + n))) {
            Iptv.Version best = ch.best();
            tests.put(ch.key, "…");
            // One at a time, with a pause: the server allows few connections at once, so parallel tests would fail.
            probes.execute(() -> {
                if (!alive) return;
                long ts = Iptv.probe(best, false);
                handler.post(() -> {
                    tests.put(ch.key, ts >= 0 ? String.format(Locale.US, "%.1fs", ts / 1000f) : "✗" + (ts < -1 ? -ts : ""));
                    grid.invalidate();
                });
                try { Thread.sleep(5000); } catch (InterruptedException ignored) {}   // the provider frees the connection
            });
        }
        grid.invalidate();
    }

    // One for the whole app: each Ao vivo opened used to leave its own thread behind.
    private static final java.util.concurrent.ExecutorService probes = java.util.concurrent.Executors.newSingleThreadExecutor();

    /** Holding OK (or MENU) on a channel: its source, favourite, mosaic. */
    void menu() {
        int i = grid.at();
        if (i >= channels.size()) return;
        Lineup.Channel ch = channels.get(i);
        ChannelMenu.show(a, lineup, ch, () -> watch(i, 0), k -> watch(i, k), () -> {
            readFavourites();
            entries();
            rail.invalidate();
            if (FAV.equals(selection)) { filled = ""; fill(); grid.ready(Math.min(i, channels.size() - 1)); } else grid.invalidate();
        });
    }

    private Runnable guideRun;

    private void showGuide(Lineup.Channel ch) {
        int gen = ++generation;
        handler.removeCallbacks(guideRun);
        // Wait a moment: running down the list shouldn't ask the server for every channel passed (nor lay the panel out again).
        guideRun = () -> {
            guideTitle.setText(ch.name);
            org.json.JSONArray alts = Lineup.toJson(ch).optJSONArray("alts");
            int n = alts == null ? 0 : alts.length();
            guideSource.setText(n == 0 ? "" : "Fonte: " + alts.optJSONObject(0).optString("label") + (n > 1 ? "  ·  " + n + " opções" : ""));
            guideNow.setText("Buscando a programação…");
            Movies.get(a).run(() -> {
                for (Iptv.Version v : ch.versions) {   // the first source that has a guide
                    if (gen != generation) break;
                    List<Iptv.Program> p = iptv.guide(v);
                    if (!p.isEmpty()) return p;
                }
                return new ArrayList<Iptv.Program>();
            }, programs -> { if (gen == generation && alive) programs(ch, programs); });
        };
        handler.postDelayed(guideRun, 280);
    }

    private void programs(Lineup.Channel ch, List<Iptv.Program> programs) {
        if (programs == null || programs.isEmpty()) { guideNow.setText("Sem programação para este canal."); return; }
        // An event: the guide says when it ends (the list's "Encerrados" follows it, not a usual length).
        long at = ch.startsAt();
        if (ch.game && at > 0) for (Iptv.Program p : programs) if (p.start <= at + 15 * 60_000L && p.end > at) { ch.endAt = p.end; break; }
        StringBuilder s = new StringBuilder();
        java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", Locale.US);
        long now = System.currentTimeMillis();
        int shown = 0;
        for (int i = 0; i < programs.size() && shown < 2; i++) {
            Iptv.Program p = programs.get(i);
            if (p.end <= now) continue;
            shown++;
            boolean on = p.start <= now && p.end > now;
            s.append(on ? "AGORA  " : "DEPOIS  " + hm.format(new java.util.Date(p.start)) + "  ").append(p.title);
            if (on && p.end > p.start) s.append("  (").append((p.end - now) / 60_000).append(" min restantes)");
            s.append('\n');
        }
        guideNow.setText(s.toString().trim());
    }

    /** Plays the channel, from its best source or the one chosen (`alt`); ▲▼ in the player go through this list of channels. */
    private void watch(int i, int alt) {
        // Up to 100 on each side: big groups would make the player's start message too large.
        int from = Math.max(0, i - 100), to = Math.min(channels.size(), i + 101);
        PlayerActivity.live(a, Lineup.toJson(channels.subList(from, to)), i - from, title(), alt);
    }
}

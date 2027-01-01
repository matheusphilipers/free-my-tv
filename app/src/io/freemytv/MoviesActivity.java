package io.freemytv;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

import static io.freemytv.TvUi.MATCH;
import static io.freemytv.TvUi.WRAP;

/**
 * "Movies & Shows": Explore (the week's highlight and rows from your preferences), Discover (filters and a grid),
 * Rankings (popular now, best of all time, by genre) and Preferences (favourite genres, genres to avoid, minimum
 * rating, your streaming services). Focusing a tab shows it. OK on a title opens its details.
 */
public class MoviesActivity extends Activity implements Movies.Listener, Iptv.Listener, Voice.Screen {
    private TvUi ui;
    private Movies movies;
    private FrameLayout content;
    private final List<TvUi.Chip> tabs = new ArrayList<>();
    private final List<Integer> tabIds = new ArrayList<>();
    private int tab = -1;
    // Tab ids. On screen: Buscar, Para você (Explore), Ao vivo, Filmes, Séries (your IPTV lists), Descobrir, Ajustes;
    // without IPTV lists: Buscar, Para você, Descobrir, Rankings, Ajustes.
    /** Light mode's pill: Home goes back to the home screen. */
    static final int T_HOME = -2;
    static final int T_EXPLORE = 0, T_DISCOVER = 1, T_RANKINGS = 2, T_PREFS = 3, T_IPTV_MOVIES = 4, T_IPTV_SHOWS = 5, T_SEARCH = 6, T_LIVE = 7;
    private LivePanel live;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** The first list changes the pill (Rankings gives its place to Descobrir), as it does on the home screen. */
    void listAdded() {
        int[] now = NavTabs.ids(this);
        boolean same = now.length == tabIds.size();
        for (int i = 0; same && i < now.length; i++) same = tabIds.get(i) == now[i];
        if (same) { if (settings != null) settings.update(); return; }
        getIntent().putExtra("tab", T_PREFS).putExtra("voice", false);
        recreate();
    }

    private long createdAt;
    private final Runnable rebuildSoon = () -> rebuild();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        createdAt = android.os.SystemClock.uptimeMillis();
        Ui.init(this);
        ui = new TvUi(this);
        movies = Movies.get(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(ui.bg);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(ui.bg));   // behind the keyboard: not white
        LinearLayout page = ui.column();
        page.setPadding(ui.px(80), ui.px(40), ui.px(80), 0);
        root.addView(page, new FrameLayout.LayoutParams(MATCH, MATCH));
        // The home screen's pill, in the same place (Home goes back there): centered at the height of the home
        // screen's corner buttons (103 of 1080).
        boolean lists = Iptv.get(this).connected();
        LinearLayout pill = ui.pill();
        for (int id : NavTabs.ids(this)) {
            // The global focus listener below switches tabs (and redirects focus coming into the pill).
            TvUi.Chip t = ui.tab(NavTabs.label(id), false);
            t.setOnClickListener(v -> { if (id == T_HOME) goHome(); else into(); });
            tabs.add(t);
            tabIds.add(id);
            pill.addView(t, ui.margins(WRAP, WRAP, 0, 0, id == T_PREFS ? 0 : 4, 0));
        }
        // The home screen's round buttons (Live TV, HDMI inputs, Settings) stay at the top right, one move past the
        // last tab, so the pill and what's beside it are the same on both screens.
        FrameLayout head = new FrameLayout(this);
        head.setClipChildren(false);
        head.addView(pill, new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER_HORIZONTAL));
        LinearLayout buttons = ui.row();
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        buttons.setClipChildren(false);
        List<HomeApps.Item> top = HomeApps.topButtons();
        for (int i = 0; i < top.size(); i++) {
            HomeApps.Item it = top.get(i);
            View btn = ui.roundButton(it.symbol, it.label, null);
            btn.setOnClickListener(v -> openTop(it, v));
            if (i < top.size() - 1) ((LinearLayout.LayoutParams) btn.getLayoutParams()).rightMargin = ui.px(20);
            buttons.addView(btn);
        }
        head.addView(buttons, new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.END | Gravity.CENTER_VERTICAL));
        page.setPadding(ui.px(80), 0, ui.px(80), 0);
        page.setClipToPadding(false);   // a focused button grows past the margin
        page.setClipChildren(false);
        page.addView(head, ui.margins(MATCH, WRAP, 0, 63, 0, 18));
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener(this::pillFocus);
        content = new FrameLayout(this);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        // Focused chips may grow a little past the edges, but what scrolls up must not pass under the pill.
        content.addOnLayoutChangeListener((v, left, top0, right, bottom, ol, ot, or, ob) ->
                v.setClipBounds(new android.graphics.Rect(-ui.px(80), -ui.px(12), right - left + ui.px(80), bottom - top0)));
        page.addView(content, ui.margins(MATCH, 0, 0, 20, 0, 0));
        ((LinearLayout.LayoutParams) content.getLayoutParams()).weight = 1;
        setContentView(root);
        int first = getIntent().getIntExtra("tab", T_EXPLORE);
        // A tab this version doesn't have (light mode: the TMDB ones) opens your lists' movies,
        // or Ajustes to add a list.
        if (!tabIds.contains(first) || first == T_HOME) first = Lite.on() ? (lists ? T_IPTV_MOVIES : T_PREFS) : T_EXPLORE;
        // The pill shows on the very first frame, exactly where the home screen's was; the tab fills in right after.
        tab = first;
        for (int i = 0; i < tabs.size(); i++) tabs.get(i).set(tabIds.get(i) == first);
        View decor = getWindow().getDecorView();
        decor.getViewTreeObserver().addOnDrawListener(new android.view.ViewTreeObserver.OnDrawListener() {
            boolean done;
            @Override public void onDraw() {
                if (done) return;
                done = true;
                decor.post(() -> {
                    decor.getViewTreeObserver().removeOnDrawListener(this);
                    if (content.getChildCount() > 0) return;   // already built (the mic opened Buscar)
                    long t = android.os.SystemClock.uptimeMillis();
                    rebuild();
                    AppLog.w("assistir: pill in " + (t - createdAt) + " ms, tab built in " + (android.os.SystemClock.uptimeMillis() - t) + " ms");
                });
            }
        });
        tabs.get(Math.max(0, tabIds.indexOf(tab))).requestFocus();
        if (getIntent().getBooleanExtra("voice", false)) root.post(this::voiceSearch);
        if (Iptv.get(this).connected()) movies.run(() -> Lineup.get(this), l -> {});   // channels ready for the search
    }

    @Override public boolean onSearchRequested(android.view.SearchEvent e) { voiceSearch(); return true; }

    @Override protected void onResume() {
        super.onResume();
        Voice.resumed(this);
        movies.addListener(this);
        if (freshShow != null) freshShow.run();
        if (browser != null) browser.update();
        Iptv.get(this).addListener(this);
        Iptv.get(this).refresh(false);
        movies.refreshHome(false);
    }

    @Override protected void onStop() {
        Voice.stopped(this);
        if (settings != null) settings.closePhone();   // the phone form closes when the screen goes
        super.onStop();
    }

    @Override protected void onPause() {
        Voice.cancel();
        movies.removeListener(this);
        Iptv.get(this).removeListener(this);
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (live != null) live.destroy();
        super.onDestroy();
    }

    @Override public void onIptv() {
        if (showOpen) return;   // a show's episodes are on screen: don't swap the grid back in under them
        if (tab == T_LIVE && live != null) live.onIptv();
        // The screen stays as it is, with the selection where it was: only what changed is filled in.
        if (settings != null) settings.update();
        if (browser != null) browser.update();
    }

    @Override public void onMovies() {
        if (settings != null) settings.onMovies();
        if (tab == T_EXPLORE && builtTab == T_EXPLORE) keepingPlace(this::rebuild);
    }

    private void show(int index) {
        if (index == tab) return;
        tab = index;
        for (int i = 0; i < tabs.size(); i++) tabs.get(i).set(tabIds.get(i) == index);
        rebuild();
    }

    /** The pill (light mode): arrows inside it change the tab; focus coming in from below lands on the selected one. */
    private void pillFocus(View old, View now) {
        if (old != null && now != null && inContent(old) && !inContent(now)) lastInside = old;
        int at = tabs.indexOf(now);
        if (at < 0) return;
        boolean inside = old != null && tabs.contains(old);
        int id = tabIds.get(at);
        if (!inside) {
            int sel = tabIds.indexOf(tab);
            if (sel >= 0 && sel != at) now.post(() -> tabs.get(sel).requestFocus());
            return;
        }
        if (id == T_HOME) return;   // OK goes there: passing by it isn't leaving
        // The pill answers at once; the tab is built once you stop on it (passing over Ao vivo doesn't build it).
        if (id == tab) return;
        tab = id;
        for (int i = 0; i < tabs.size(); i++) tabs.get(i).set(tabIds.get(i) == id);
        handler.removeCallbacks(rebuildSoon);
        handler.postDelayed(rebuildSoon, 220);
    }

    private Ajustes settings;
    private IptvBrowser browser;
    /** Where ▼ from the pill goes in this tab, and where the remote was before going up (it returns there). */
    private View enter, lastInside;

    private boolean inContent(View v) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p == content) return true;
        return false;
    }

    /** From the top into the tab: back to where it was, or its first item. */
    private boolean into() {
        if (builtTab != tab) { handler.removeCallbacks(rebuildSoon); rebuild(); }   // ▼ before the tab had been built
        if (lastInside != null && lastInside.isAttachedToWindow() && lastInside.isShown() && inContent(lastInside) && lastInside.requestFocus()) return true;
        if (enter != null && enter.isFocusable() && enter.requestFocus()) return true;
        return content.requestFocus(View.FOCUS_DOWN);
    }

    /** Up to the pill, on the tab that's open. */
    void toPill() {
        int at = tabIds.indexOf(tab);
        if (at >= 0) tabs.get(at).requestFocus();
    }

    /** Builds the tab again with the remote's selection at the same height in it. */
    private void keepingPlace(Runnable build) {
        View f = getCurrentFocus();
        boolean inside = f != null && inContent(f);
        android.graphics.Rect r = new android.graphics.Rect();
        if (inside) f.getGlobalVisibleRect(r);
        build.run();
        if (!inside) return;
        content.post(() -> {
            View near = null;
            int best = Integer.MAX_VALUE;
            android.graphics.Rect at = new android.graphics.Rect();
            for (View v : content.getFocusables(View.FOCUS_DOWN)) {
                if (!v.getGlobalVisibleRect(at)) continue;
                int d = Math.abs(at.centerX() - r.centerX()) + Math.abs(at.centerY() - r.centerY());
                if (d < best) { best = d; near = v; }
            }
            if (near != null) near.requestFocus(); else toPill();
        });
    }

    /** A round button at the top right: Live TV and Settings open from here; the HDMI inputs list lives on the home screen. */
    private void openTop(HomeApps.Item it, View from) {
        if (it.kind == HomeApps.INPUTS) {
            Lite.openInputs = true;
            goHome();
            return;
        }
        int[] at = new int[2];
        from.getLocationOnScreen(at);
        if (!HomeApps.open(this, it, from, at[0], at[1], from.getWidth(), from.getHeight()))
            TvUi.notice(this, Ui.trf("Couldn't open {app}.", "app", it.label), false);
    }

    /** The home screen's pill opened another tab while this screen was kept: switch to it. */
    @Override protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        int t = intent.getIntExtra("tab", tab);
        int at = tabIds.indexOf(t);
        if (at < 0 || t == T_HOME) return;
        if (t != tab || t != builtTab || showOpen) {
            tab = -1;   // force the rebuild (and close a show's episodes)
            show(t);
        }
        tabs.get(at).requestFocus();
    }

    /** Kept in the background on a 1 GB box only while there's memory to spare. */
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW && !hasWindowFocus()) finish();
    }

    /**
     * Back to the home screen, its pill focused on Home, without an animation (the pill stays put). This screen is
     * kept behind it, so the next tab from the home screen's pill opens at once instead of being built again.
     */
    private void goHome() {
        Lite.navBack = true;
        handler.removeCallbacks(rebuildSoon);
        if (!moveTaskToBack(true)) finish();
        overridePendingTransition(0, 0);
    }

    /** The tab whose content is on screen: `tab` runs ahead of it while a rebuild is pending (and it can be cancelled). */
    private int builtTab = -2;

    private void rebuild() {
        showOpen = false;
        builtTab = tab;
        content.removeAllViews();
        if (live != null) { live.destroy(); live = null; }
        View v;
        if (settings != null) { settings.destroy(); settings = null; }
        browser = null;
        enter = lastInside = null;
        freshShow = null;
        if (!Iptv.get(this).connected() && (tab == T_LIVE || tab == T_IPTV_MOVIES || tab == T_IPTV_SHOWS)) {
            LinearLayout empty = ui.column();
            empty.setGravity(Gravity.CENTER);
            empty.addView(ui.text("Nenhuma lista ainda", 34, Ui.semibold, ui.ink));
            empty.addView(ui.text("Seus filmes, séries e canais aparecem aqui depois de adicionar a sua.", 22, Ui.medium, ui.dim), ui.margins(WRAP, WRAP, 0, 14, 0, 30));
            empty.addView(ui.button("Adicionar lista", true, () -> { show(T_PREFS); toPill(); into(); }));
            content.addView(empty, new FrameLayout.LayoutParams(MATCH, MATCH));
            return;
        }
        switch (tab) {
            case T_LIVE:
                live = new LivePanel(this, ui, getIntent().getStringExtra("group"), this::toPill);
                getIntent().removeExtra("group");
                v = live.view;
                enter = live.rail;
                break;
            case T_DISCOVER: v = new Discover().view; break;
            case T_RANKINGS: v = new Rankings().view; break;
            case T_PREFS: settings = new Ajustes(this, ui); v = settings.view; enter = settings.rail; break;
            case T_IPTV_MOVIES: browser = new IptvBrowser("movie"); v = browser.view; enter = browser.rail; break;
            case T_IPTV_SHOWS: browser = new IptvBrowser("tv"); v = browser.view; enter = browser.rail; break;
            case T_SEARCH: v = new Search().view; break;
            default: v = explore(); break;
        }
        content.addView(v, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    // MARK: - Explore

    private View explore() {
        Movies.Home home = movies.home;
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, ui.px(10), 0, ui.px(60));
        LinearLayout col = ui.column();
        col.setClipChildren(false);
        scroll.addView(col);
        if (home == null) {
            col.addView(ui.text(Lite.tmdbKey().isEmpty() ? "Falta a chave do TMDB no config.properties." : "Carregando sugestões…", 26, Ui.medium, ui.dim));
            return scroll;
        }
        if (home.hero != null) col.addView(hero(home.hero, home.heroLabel), ui.margins(MATCH, ui.px(440), 0, 0, 0, 30));
        // What's yours first: where you stopped, your channels, your list; then the week.
        View going = resumeRow();
        if (going != null) col.addView(going);
        Lineup lineup = Lineup.ready(this);
        if (lineup != null && !lineup.favourites().isEmpty())
            col.addView(channelRow("Seus canais", "favoritos · ao vivo agora", lineup.favourites(), "Seus canais", () -> openLive(LivePanel.FAV)),
                    ui.margins(MATCH, WRAP, 0, 20, 0, 0));
        List<Movies.Title> mine = movies.myList();
        if (!mine.isEmpty()) col.addView(posterRow("Minha lista", "Seus favoritos · “+ Minha lista” nos detalhes de um filme ou série", mine, false));
        for (Movies.Row r : home.rows) col.addView(posterRow(r.title, r.subtitle, r.items, r.ranked));
        return scroll;
    }

    private View hero(Movies.Title t, String label) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(TvUi.round(0xFF1A2230, 32 * ui.k));
        box.setClipToOutline(true);
        ImageView back = new ImageView(this);
        back.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Img.into(back, Img.tmdb(t.backdrop, "w1280"), ui.px(1760));
        box.addView(back, new FrameLayout.LayoutParams(MATCH, MATCH));
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] {0xF20B0E14, 0xB30B0E14, 0x1A0B0E14}));
        box.addView(shade, new FrameLayout.LayoutParams(MATCH, MATCH));
        LinearLayout info = ui.column();
        info.setPadding(ui.px(52), ui.px(44), ui.px(52), ui.px(40));
        info.addView(ui.text(label, 19, Ui.semibold, TvUi.ACCENT));
        info.addView(ui.line(t.name, 64, Ui.semibold, 0xFFFFFFFF, 1), ui.margins(ui.px(1100), WRAP, 0, 14, 0, 0));
        String meta = t.kindLabel() + (t.year.isEmpty() ? "" : " · " + t.year) + (Movies.firstGenre(t).isEmpty() ? "" : " · " + Movies.firstGenre(t));
        info.addView(ui.text(meta, 22, Ui.medium, 0xBFFFFFFF), ui.margins(WRAP, WRAP, 0, 14, 0, 0));
        LinearLayout chips = ui.row();
        TextView score = ui.text("TMDB " + Movies.rating(t.rating), 19, Ui.semibold, 0xFF0D253F);
        score.setPadding(ui.px(14), ui.px(8), ui.px(14), ui.px(8));
        score.setBackground(TvUi.round(0xFF01B4E4, 10 * ui.k));
        chips.addView(score);
        TextView votes = ui.text(Movies.votes(t.votes), 19, Ui.semibold, 0xFFFFFFFF);
        votes.setPadding(ui.px(14), ui.px(8), ui.px(14), ui.px(8));
        votes.setBackground(TvUi.round(0x24FFFFFF, 10 * ui.k));
        chips.addView(votes, ui.margins(WRAP, WRAP, 10, 0, 0, 0));
        TextView where = ui.text("", 19, Ui.semibold, 0xFFFFFFFF);
        where.setPadding(ui.px(14), ui.px(8), ui.px(14), ui.px(8));
        where.setBackground(TvUi.round(0x24FFFFFF, 10 * ui.k));
        where.setVisibility(View.GONE);
        chips.addView(where, ui.margins(WRAP, WRAP, 10, 0, 0, 0));
        info.addView(chips, ui.margins(WRAP, WRAP, 0, 16, 0, 0));
        info.addView(ui.line(t.overview, 22, Ui.regular, 0xD9FFFFFF, 3), ui.margins(ui.px(900), WRAP, 0, 16, 0, 0));
        LinearLayout buttons = ui.row();
        TvUi.Chip watch = ui.button("Ver onde assistir", true, () -> TvUi.open(this, t));
        TvUi.Chip more = ui.button("Mais detalhes", false, () -> TvUi.open(this, t));
        more.setOnFocusChangeListener((v, f) -> { more.paint(); if (!f) { more.setBackground(TvUi.round(0x33FFFFFF, 23 * 0.6f * ui.k)); more.setTextColor(0xFFFFFFFF); } });
        more.setBackground(TvUi.round(0x33FFFFFF, 23 * 0.6f * ui.k));
        more.setTextColor(0xFFFFFFFF);
        buttons.addView(watch);
        buttons.addView(more, ui.margins(WRAP, WRAP, 14, 0, 0, 0));
        info.addView(buttons, ui.margins(WRAP, WRAP, 0, 20, 0, 0));
        box.addView(info, new FrameLayout.LayoutParams(MATCH, MATCH));
        movies.run(() -> movies.providers(t), list -> {
            if (list == null || list.isEmpty()) return;
            Movies.Provider p = list.get(0);
            where.setText(p.name);
            where.setVisibility(View.VISIBLE);
            if (p.pkg != null) {
                watch.setText("Assistir no " + p.name);
                watch.setOnClickListener(v -> HomeApps.open(this, HomeApps.app(p.pkg, p.name), v, 0, 0, v.getWidth(), v.getHeight()));
            }
        });
        return box;
    }

    /** Continue watching: what you stopped in the middle of, with how much is left; OK picks it up. */
    private View resumeRow() {
        List<org.json.JSONObject> list = PlayerActivity.Resume.list(this, 10);
        if (list.isEmpty()) return null;
        LinearLayout col = ui.column();
        col.setClipChildren(false);
        LinearLayout head = ui.row();
        head.addView(ui.text("Continuar assistindo", 30, Ui.semibold, ui.ink));
        head.addView(ui.text("das suas listas", 21, Ui.medium, ui.dim), ui.margins(WRAP, WRAP, 16, 0, 0, 0));
        col.addView(head, ui.margins(WRAP, WRAP, 4, 20, 0, 18));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipChildren(false);
        hs.setClipToPadding(false);
        hs.setPadding(ui.px(10), ui.px(16), ui.px(60), ui.px(24));
        LinearLayout line = ui.row();
        line.setClipChildren(false);
        line.setGravity(Gravity.TOP);
        for (org.json.JSONObject o : list) {
            LinearLayout card = ui.column();
            card.setFocusable(true);
            card.setClickable(true);
            FrameLayout tile = new FrameLayout(this);
            tile.setBackground(TvUi.round(ui.chip, 18 * ui.k));
            tile.setClipToOutline(true);
            ImageView img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Img.into(img, o.optString("image"), ui.px(176));
            tile.addView(img, new FrameLayout.LayoutParams(MATCH, MATCH));
            float done = o.optInt("dur") > 0 ? o.optInt("pos") / (float) o.optInt("dur") : 0;
            View track = new View(this);
            track.setBackgroundColor(0x66FFFFFF);
            FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(MATCH, ui.px(6), Gravity.BOTTOM);
            tile.addView(track, tp);
            View bar = new View(this);
            bar.setBackgroundColor(TvUi.ACCENT);
            tile.addView(bar, new FrameLayout.LayoutParams(Math.round(ui.px(176) * done), ui.px(6), Gravity.BOTTOM | Gravity.START));
            card.addView(tile, new LinearLayout.LayoutParams(ui.px(176), ui.px(264)));
            int left = Math.max(1, (o.optInt("dur") - o.optInt("pos")) / 60000);
            card.addView(ui.line(o.optString("title"), 18, Ui.semibold, ui.ink, 1), ui.margins(ui.px(176), WRAP, 0, 10, 0, 0));
            card.addView(ui.line("faltam " + left + " min", 15, Ui.medium, ui.dim, 1), ui.margins(ui.px(176), WRAP, 0, 3, 0, 0));
            card.setOnFocusChangeListener((v, f) -> TvUi.grow(card, f, 1.08f));
            card.setOnClickListener(v -> {
                org.json.JSONArray next;
                try { next = new org.json.JSONArray(o.optString("next", "[]")); } catch (Exception e) { next = new org.json.JSONArray(); }
                PlayerActivity.play(this, o.optString("url"), o.optString("title"), o.optString("sub"), o.optString("key"),
                        o.optString("image"), o.optString("kind"), o.optInt("tmdb"), next);
            });
            line.addView(card, ui.margins(ui.px(176), WRAP, 0, 0, 24, 0));
        }
        hs.addView(line);
        col.addView(hs);
        return col;
    }

    private View posterRow(String title, String subtitle, List<Movies.Title> items, boolean ranked) {
        LinearLayout col = ui.column();
        col.setClipChildren(false);
        LinearLayout head = ui.row();
        head.addView(ui.text(title, 30, Ui.semibold, ui.ink));
        head.addView(ui.text(subtitle, 21, Ui.medium, ui.dim), ui.margins(WRAP, WRAP, 16, 0, 0, 0));
        col.addView(head, ui.margins(WRAP, WRAP, 4, 20, 0, 18));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipChildren(false);
        hs.setClipToPadding(false);
        hs.setPadding(ui.px(10), ui.px(16), ui.px(60), ui.px(24));
        LinearLayout line = ui.row();
        line.setClipChildren(false);
        line.setGravity(Gravity.BOTTOM);
        for (Movies.Title t : items) {
            if (ranked) {
                TextView n = ui.text(String.valueOf(t.rank), 150, Ui.semibold, ui.dark ? 0x26FFFFFF : 0x24000000);
                line.addView(n, ui.margins(WRAP, WRAP, 0, 0, -18, -10));
            }
            TvUi.Poster p = ui.new Poster(t, ui.px(176), ui.px(264), true);
            p.setOnClickListener(v -> TvUi.open(this, t));
            line.addView(p, ui.margins(ui.px(176), ui.px(264), 0, 0, 24, 0));
        }
        hs.addView(line);
        col.addView(hs);
        return col;
    }

    /** A row of live channels (each once, with the lists it's in); OK plays it, ▲▼ in the player go through the row. */
    View channelRow(String title, String subtitle, List<Lineup.Channel> chans, String playTitle, Runnable more) {
        LinearLayout box = ui.column();
        box.setClipChildren(false);
        LinearLayout head = ui.row();
        head.addView(ui.text(title, 28, Ui.semibold, ui.ink));
        head.addView(ui.text(subtitle, 20, Ui.medium, ui.dim), ui.margins(WRAP, WRAP, 14, 0, 0, 0));
        box.addView(head, ui.margins(WRAP, WRAP, 4, 6, 0, 10));
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(MoviesActivity.this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipChildren(false);
        hs.setClipToPadding(false);
        hs.setPadding(ui.px(10), ui.px(14), ui.px(60), ui.px(24));
        LinearLayout line = ui.row();
        line.setGravity(Gravity.TOP);
        line.setClipChildren(false);
        for (int i = 0; i < chans.size(); i++) {
            final int index = i;
            Lineup.Channel ch = chans.get(i);
            LinearLayout card = ui.column();
            card.setFocusable(true);
            card.setClickable(true);
            FrameLayout tile = new FrameLayout(MoviesActivity.this);
            android.graphics.drawable.GradientDrawable normal = TvUi.round(ui.chip, 18 * ui.k), on = TvUi.round(0xFFFFFFFF, 18 * ui.k);
            on.setStroke(ui.px(4), TvUi.ACCENT);
            tile.setBackground(normal);
            ImageView img = new ImageView(MoviesActivity.this);
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            img.setPadding(ui.px(22), ui.px(18), ui.px(22), ui.px(18));
            Img.into(img, ch.icon, ui.px(240));
            tile.addView(img, new FrameLayout.LayoutParams(MATCH, MATCH));
            int st = ch.state(System.currentTimeMillis());
            TextView live = ui.text(st == Lineup.PRE ? "HOJE " + ch.time() : st == Lineup.ENDED ? "ENCERRADO" : "AO VIVO", 13, Ui.semibold, 0xFFFFFFFF);
            live.setPadding(ui.px(8), ui.px(3), ui.px(8), ui.px(3));
            live.setBackground(TvUi.round(st == Lineup.PRE ? 0xCC2C2C2E : st == Lineup.ENDED ? 0x995A5A5E : 0xFFE5252A, 6 * ui.k));
            if (st == Lineup.ENDED) card.setAlpha(0.55f);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.START);
            lp.setMargins(ui.px(10), ui.px(10), 0, 0);
            tile.addView(live, lp);
            card.addView(tile, new LinearLayout.LayoutParams(ui.px(240), ui.px(136)));
            card.addView(ui.line(ch.name, 19, Ui.semibold, ui.ink, 1), ui.margins(ui.px(240), WRAP, 0, 10, 0, 0));
            card.addView(ui.line(ch.meta(), 15, Ui.medium, ui.dim, 1), ui.margins(ui.px(240), WRAP, 0, 2, 0, 0));
            card.setOnFocusChangeListener((v, f) -> {
                tile.setBackground(f ? on : normal);
                TvUi.grow(card, f, 1.06f);
            });
            card.setOnClickListener(v -> { if (!Lineup.notNow(MoviesActivity.this, ch)) PlayerActivity.live(MoviesActivity.this, Lineup.toJson(chans), index, playTitle); });
            line.addView(card, ui.margins(ui.px(240), WRAP, 0, 0, 24, 0));
        }
        if (more != null) {
            TvUi.Chip all = ui.chip("Ver todos", false, null);
            all.setOnClickListener(v -> more.run());
            line.addView(all, ui.margins(WRAP, WRAP, 0, 44, 24, 0));
        }
        hs.addView(line);
        box.addView(hs);
        return box;
    }


    // MARK: - Discover

    interface Getter { String get(); }
    interface Setter { void set(String v); }

    private final class Discover {
        final LinearLayout view = ui.row();
        private List<Movies.Title> found = new ArrayList<>();
        private final Cells.Posters posters = new Cells.Posters(ui) {
            @Override public String name(int i) { return found.get(i).name; }
            @Override String image(int i) { return Img.tmdb(found.get(i).poster, "w342"); }
            @Override String badge(int i) { return "★ " + Movies.rating(found.get(i).rating); }
            @Override String mark(int i) { return Iptv.get(MoviesActivity.this).has(found.get(i)) ? "IPTV" : ""; }
            @Override String meta(int i) {
                Movies.Title t = found.get(i);
                return (t.year.isEmpty() ? t.kindLabel() : t.year) + (Movies.firstGenre(t).isEmpty() ? "" : " · " + Movies.firstGenre(t));
            }
            @Override public void open(int i) { TvUi.open(MoviesActivity.this, found.get(i)); }
        };
        private final Grid grid = posters.grid = new Grid(ui, 6, 188, Cells.Posters.tall(188), 24, 26, posters).pad(12, 20, 40);
        private final TextView count = ui.text("", 30, Ui.semibold, ui.ink), summary = ui.text("", 21, Ui.medium, ui.dim);
        private String kind = "movie", sort = "popularity.desc";
        private int min = 7;
        private boolean onlyIptv;
        private final List<String> genres = new ArrayList<>(), eras = new ArrayList<>(), services = new ArrayList<>();
        private int generation;

        Discover() {
            view.setGravity(Gravity.TOP);
            services.addAll(movies.subscriptions());
            ScrollView filters = new ScrollView(MoviesActivity.this);
            filters.setVerticalScrollBarEnabled(false);
            filters.setClipToPadding(false);
            LinearLayout f = ui.column();
            f.setPadding(ui.px(28), ui.px(26), ui.px(28), ui.px(26));
            GradientDrawable d = TvUi.round(ui.panel, 28 * ui.k);
            d.setStroke(ui.px(1.5f), ui.panelLine);
            f.setBackground(d);
            filters.addView(f);
            group(f, "TIPO", new String[] {"Filmes", "Séries"}, new String[] {"movie", "tv"}, true, () -> kind, v -> { kind = v; load(); });
            List<String> keys = new ArrayList<>(), names = new ArrayList<>();
            for (String[] g : Movies.GENRES) { keys.add(g[0]); names.add(g[1]); }
            multi(f, "GÊNEROS", names, keys, genres);
            group(f, "NOTA MÍNIMA", new String[] {"Todas", "6+", "7+", "8+"}, new String[] {"0", "6", "7", "8"}, true, () -> String.valueOf(min), v -> { min = Integer.parseInt(v); load(); });
            List<String> eraNames = java.util.Arrays.asList("2020s", "2010s", "2000s", "Anos 90", "Clássicos");
            multi(f, "ÉPOCA", eraNames, eraNames, eras);
            List<String> svc = new ArrayList<>();
            for (Object[] s : Movies.SERVICES) svc.add((String) s[0]);
            multi(f, "NOS STREAMINGS", svc, svc, services);
            if (Iptv.get(MoviesActivity.this).connected()) {
                label(f, "IPTV");
                TvUi.Chip mine = ui.chip("Só o que tem no meu IPTV", false, null);
                mine.setOnClickListener(x -> { onlyIptv = !onlyIptv; mine.set(onlyIptv); load(); });
                wrapRow(f).addView(mine);
            }
            group(f, "ORDENAR POR", new String[] {"Populares", "Melhor nota", "Recentes"}, new String[] {"popularity.desc", "vote_average.desc", "date"}, true, () -> sort, v -> { sort = v; load(); });
            view.addView(filters, ui.margins(ui.px(450), MATCH, 0, 0, 32, 30));
            LinearLayout right = ui.column();
            right.setClipChildren(false);
            LinearLayout head = ui.row();
            head.addView(count);
            head.addView(summary, ui.margins(WRAP, WRAP, 16, 0, 0, 0));
            right.addView(head, ui.margins(MATCH, WRAP, 0, 4, 0, 16));
            grid.up = MoviesActivity.this::toPill;
            right.addView(grid, new LinearLayout.LayoutParams(MATCH, 0, 1));
            view.addView(right, new LinearLayout.LayoutParams(0, MATCH, 1));
            load();
        }

        private void label(LinearLayout f, String s) {
            f.addView(ui.text(s, 16, Ui.semibold, ui.dim), ui.margins(WRAP, WRAP, 0, 18, 0, 12));
        }

        private LinearLayout wrapRow(LinearLayout f) {
            LinearLayout r = ui.row();
            f.addView(r, ui.margins(MATCH, WRAP, 0, 0, 0, 10));
            return r;
        }

        /** One choice among a few. */
        private void group(LinearLayout f, String title, String[] labels, String[] values, boolean single, Getter get, Setter set) {
            label(f, title);
            LinearLayout r = wrapRow(f);
            List<TvUi.Chip> chips = new ArrayList<>();
            for (int i = 0; i < labels.length; i++) {
                String v = values[i];
                TvUi.Chip c = ui.chip(labels[i], v.equals(get.get()), null);
                c.setOnClickListener(x -> { set.set(v); for (int j = 0; j < chips.size(); j++) chips.get(j).set(values[j].equals(v)); });
                chips.add(c);
                r.addView(c, ui.margins(WRAP, WRAP, 0, 0, 10, 0));
            }
        }

        /** Several on or off, in rows of up to three. */
        private void multi(LinearLayout f, String title, List<String> labels, List<String> values, List<String> on) {
            label(f, title);
            LinearLayout r = null;
            float used = 999;
            for (int i = 0; i < labels.size(); i++) {
                String v = values.get(i);
                TvUi.Chip c = ui.chip(labels.get(i), on.contains(v), null);
                c.setOnClickListener(x -> {
                    if (on.contains(v)) on.remove(v); else on.add(v);
                    c.set(on.contains(v));
                    load();
                });
                float w = c.getPaint().measureText(labels.get(i)) + ui.px(48);
                if (r == null || used + w > ui.px(390)) { r = wrapRow(f); used = 0; }
                r.addView(c, ui.margins(WRAP, WRAP, 0, 0, 10, 0));
                used += w + ui.px(10);
            }
        }

        private final Runnable reload = this::fetch;

        private void load() {
            handler.removeCallbacks(reload);
            handler.postDelayed(reload, 450);
        }

        private void fetch() {
            int gen = ++generation;
            Movies.Filter f = new Movies.Filter();
            f.genres.addAll(genres);
            f.minRating = min;
            f.minVotes = sort.equals("vote_average.desc") ? 300 : 50;
            f.sort = sort.equals("date") ? (kind.equals("tv") ? "first_air_date.desc" : "primary_release_date.desc") : sort;
            int from = 0, to = 0;
            for (String e : eras) {
                int a, b;
                switch (e) {
                    case "2020s": a = 2020; b = Calendar.getInstance().get(Calendar.YEAR); break;
                    case "2010s": a = 2010; b = 2019; break;
                    case "2000s": a = 2000; b = 2009; break;
                    case "Anos 90": a = 1990; b = 1999; break;
                    default: a = 1900; b = 1989; break;
                }
                from = from == 0 ? a : Math.min(from, a);
                to = Math.max(to, b);
            }
            if (sort.equals("date")) to = to == 0 ? Calendar.getInstance().get(Calendar.YEAR) : to;
            f.fromYear = from;
            f.toYear = to;
            f.services.addAll(services);
            f.mine = !services.isEmpty();
            StringBuilder s = new StringBuilder();
            for (String g : genres) s.append(s.length() == 0 ? "" : " + ").append(Movies.genreName(g));
            if (s.length() == 0) s.append("Todos os gêneros");
            if (min > 0) s.append(" · ★ ").append(min).append("+");
            if (from > 0) s.append(" · ").append(from).append("–").append(to);
            if (!services.isEmpty()) s.append(" · ").append(services.size() == 1 ? services.get(0) : services.size() + " streamings");
            summary.setText(s);
            count.setText("Buscando…");
            String k = kind;
            movies.run(() -> {
                List<Movies.Title> all = new ArrayList<>();
                for (int p = 1; p <= (onlyIptv ? 8 : 3); p++) {
                    f.page = p;
                    List<Movies.Title> page = movies.discover(k, f);
                    all.addAll(page);
                    if (page.size() < 20) break;
                }
                return all;
            }, list -> {
                if (gen != generation) return;
                show(list == null ? new ArrayList<>() : list);
            });
        }

        private void show(List<Movies.Title> list) {
            int total = movies.lastTotal;
            if (onlyIptv) {
                Iptv iptv = Iptv.get(MoviesActivity.this);
                List<Movies.Title> mine = new ArrayList<>();
                for (Movies.Title t : list) if (iptv.has(t)) mine.add(t);
                list = mine;
                total = mine.size();
            }
            count.setText(list.isEmpty() ? "Nada encontrado" : total > list.size() ? total + " títulos" : list.size() + " títulos");
            found = list;
            posters.changed();
            grid.items(list.size());
        }
    }

    // MARK: - Rankings

    private final class Rankings {
        final LinearLayout view = ui.column();
        private final LinearLayout cols = ui.row();
        private String genre;
        private boolean national;
        private int generation;

        Rankings() {
            LinearLayout chips = ui.row();
            chips.addView(ui.text("RANKING POR GÊNERO", 17, Ui.semibold, ui.dim), ui.margins(WRAP, WRAP, 0, 0, 18, 0));
            String[][] options = {{"Todos", null}, {"Suspense", "suspense"}, {"Ficção científica", "ficcao"}, {"Comédia", "comedia"},
                    {"Drama", "drama"}, {"Terror", "terror"}, {"Animação", "animacao"}, {"Crime", "crime"}, {"Nacionais", "BR"}};
            List<TvUi.Chip> all = new ArrayList<>();
            for (String[] o : options) {
                TvUi.Chip c = ui.chip(o[0], o[1] == null, null);
                c.setOnClickListener(v -> {
                    national = "BR".equals(o[1]);
                    genre = national ? null : o[1];
                    for (TvUi.Chip x : all) x.set(x == c);
                    load();
                });
                all.add(c);
                chips.addView(c, ui.margins(WRAP, WRAP, 0, 0, 10, 0));
            }
            view.addView(chips, ui.margins(MATCH, WRAP, 0, 0, 0, 22));
            cols.setGravity(Gravity.TOP);
            view.addView(cols, new LinearLayout.LayoutParams(MATCH, 0, 1));
            load();
        }

        private void load() {
            int gen = ++generation;
            cols.removeAllViews();
            String[] titles = {"POPULARES NOS STREAMINGS", "FILMES MAIS BEM AVALIADOS", "SÉRIES MAIS BEM AVALIADAS"};
            String[] subs = {"Esta semana, no Brasil", "De todos os tempos, nota dos usuários", "De todos os tempos, nota dos usuários"};
            for (int i = 0; i < 3; i++) {
                LinearLayout col = ui.column();
                col.addView(ui.text(titles[i], 17, Ui.semibold, ui.dim));
                col.addView(ui.text(subs[i], 17, Ui.medium, ui.faint), ui.margins(WRAP, WRAP, 0, 6, 0, 10));
                View box = ui.panel(col, 26);
                cols.addView(box, new LinearLayout.LayoutParams(0, MATCH, 1));
                if (i < 2) ((LinearLayout.LayoutParams) box.getLayoutParams()).rightMargin = ui.px(28);
                final int which = i;
                movies.run(() -> {
                    if (which == 0) {
                        if (genre == null && !national) return merge10(movies.popular("movie"), movies.popular("tv"));
                        Movies.Filter f = new Movies.Filter().popular();
                        if (genre != null) f.genres.add(genre);
                        f.national = national;
                        return rank(merge10(movies.discover("movie", f), movies.discover("tv", f)));
                    }
                    return movies.topRated(which == 1 ? "movie" : "tv", genre, national);
                }, list -> {
                    if (gen != generation) return;
                    if (list == null || list.isEmpty()) {
                        col.addView(ui.text("Sem títulos aqui.", 20, Ui.medium, ui.dim));
                        return;
                    }
                    for (int j = 0; j < list.size() && j < 10; j++) col.addView(rankRow(list.get(j)), ui.margins(MATCH, ui.px(70), 0, 0, 0, 0));
                });
            }
        }

        private List<Movies.Title> merge10(List<Movies.Title> a, List<Movies.Title> b) {
            List<Movies.Title> out = new ArrayList<>();
            for (int i = 0; out.size() < 10 && i < Math.max(a.size(), b.size()); i++) {
                if (i < a.size()) out.add(a.get(i));
                if (i < b.size() && out.size() < 10) out.add(b.get(i));
            }
            return rank(out);
        }

        private List<Movies.Title> rank(List<Movies.Title> l) {
            for (int i = 0; i < l.size(); i++) l.get(i).rank = i + 1;
            return l;
        }

        private View rankRow(Movies.Title t) {
            LinearLayout r = ui.row();
            r.setFocusable(true);
            r.setClickable(true);
            r.setPadding(ui.px(8), 0, ui.px(8), 0);
            r.setOnClickListener(v -> TvUi.open(MoviesActivity.this, t));
            r.setOnFocusChangeListener((v, f) -> v.setBackground(f ? TvUi.round(0xFFFFFFFF, 14 * ui.k) : null));
            TextView n = ui.text(String.valueOf(t.rank), 30, Ui.semibold, t.rank <= 3 ? ui.ink : ui.faint);
            n.setGravity(Gravity.END);
            r.addView(n, TvUi.lp(ui.px(44), WRAP));
            ImageView poster = new ImageView(MoviesActivity.this);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            poster.setBackground(TvUi.round(ui.dark ? 0xFF2A2D35 : 0xFFCDD1D8, 8 * ui.k));
            poster.setClipToOutline(true);
            Img.into(poster, Img.tmdb(t.poster, "w92"), ui.px(40));
            r.addView(poster, ui.margins(ui.px(40), ui.px(58), 16, 0, 16, 0));
            LinearLayout text = ui.column();
            text.addView(ui.line(t.name, 20, Ui.semibold, ui.ink, 1));
            String meta = (t.year.isEmpty() ? t.kindLabel() : t.year) + (Movies.firstGenre(t).isEmpty() ? "" : " · " + Movies.firstGenre(t));
            text.addView(ui.line(meta, 16, Ui.medium, ui.dim, 1), ui.margins(WRAP, WRAP, 0, 4, 0, 0));
            r.addView(text, new LinearLayout.LayoutParams(0, WRAP, 1));
            TextView rate = ui.text("★ " + Movies.rating(t.rating), 18, Ui.semibold, 0xFFFFFFFF);
            rate.setPadding(ui.px(10), ui.px(7), ui.px(10), ui.px(7));
            rate.setBackground(TvUi.round(t.rating >= 8.5 ? 0xFF0A7A3F : t.rating >= 7.5 ? 0xFF2E8B57 : 0xFF8A6D1F, 9 * ui.k));
            r.addView(rate);
            // Focused rows go dark on white: recolor the texts.
            r.setOnFocusChangeListener((v, f) -> {
                v.setBackground(f ? TvUi.round(0xFFFFFFFF, 14 * ui.k) : null);
                int ink = f ? 0xFF1C1C1E : ui.ink, dim = f ? 0xFF6B6B70 : ui.dim;
                ((TextView) text.getChildAt(0)).setTextColor(ink);
                ((TextView) text.getChildAt(1)).setTextColor(dim);
                n.setTextColor(f ? 0xFF1C1C1E : t.rank <= 3 ? ui.ink : ui.faint);
            });
            return r;
        }
    }

    // MARK: - Preferences

    // MARK: - Your IPTV list

    android.widget.EditText field(String hint, String value, boolean password) {
        android.widget.EditText e = new android.widget.EditText(this);
        e.setSingleLine(true);
        e.setHint(hint);
        e.setText(value);
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 24 * ui.k);
        e.setTypeface(Ui.medium);
        e.setPadding(ui.px(22), 0, ui.px(22), 0);
        e.setInputType(password ? android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                : android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI
                        | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);   // the keyboard mustn't "fix" a user name
        GradientDrawable rest = TvUi.round(ui.chip, 16 * ui.k), on = TvUi.round(ui.focus, 16 * ui.k);
        rest.setStroke(ui.px(1.5f), ui.panelLine);
        View.OnFocusChangeListener look = (v, f) -> {
            e.setBackground(f ? on : rest);
            e.setTextColor(f ? ui.focusText : ui.ink);
            e.setHintTextColor(f ? Ui.alpha(ui.focusText, 0.55f) : ui.dim);
        };
        look.onFocusChange(e, false);
        e.setOnFocusChangeListener(look);
        return e;
    }

    // MARK: - IPTV: the provider's own categories

    /** An IPTV item: its TMDB page when we know (or find) it; a movie we can't find just plays. */
    private void openIptv(Iptv.Version v) {
        if (Lite.on()) {
            // No TMDB pages: a movie plays, a show opens its seasons and episodes from the list.
            if (v.kind.equals("tv")) openShow(v);
            else PlayerActivity.play(this, Iptv.movieUrl(v), Iptv.name(v), (v.year.isEmpty() ? "" : v.year + " · ") + v.label() + " · " + v.source.name, Iptv.keyOf(v), v.icon, "movie", 0, null, v.tag());
            return;
        }
        if (v.tmdb > 0) { TvUi.open(this, v.kind, v.tmdb); return; }
        if (v.kind.equals("tv") && Lite.tmdbKey().isEmpty()) { openShow(v); return; }
        TvUi.notice(this, "Procurando…", false);
        String name = v.title.isEmpty() ? Iptv.display(v) : v.title;
        movies.run(() -> movies.search(v.kind, name, v.year), id -> {
            if (id != null && id > 0) TvUi.open(this, v.kind, id);
            else if (v.kind.equals("movie")) PlayerActivity.play(this, Iptv.movieUrl(v), Iptv.name(v), (v.year.isEmpty() ? "" : v.year + " · ") + v.label() + " · " + v.source.name, Iptv.keyOf(v), v.icon, "movie", 0, null, v.tag());
            else openShow(v);   // not in the catalog: its episodes, straight from the list
        });
    }

    /** Light mode's show page: seasons and episodes straight from the list, text only. Back returns to the grid. */
    private boolean showOpen;

    private int showLoads;

    private void openShow(Iptv.Version show) { openShow(show, null, true); }

    /** `same`: the show in all your lists (null: to be looked up); with `auto`, a list that doesn't answer gives way to the next. */
    private void openShow(Iptv.Version wanted, List<Iptv.Version> known, boolean auto) {
        showOpen = true;
        final int ask = ++showLoads;
        content.removeAllViews();
        LinearLayout col = ui.column();
        col.addView(ui.line(Iptv.display(wanted), 34, Ui.semibold, ui.ink, 1));
        TextView wait = ui.text("Carregando episódios…", 24, Ui.medium, ui.dim);
        col.addView(wait, ui.margins(WRAP, WRAP, 0, 16, 0, 0));
        content.addView(col, new FrameLayout.LayoutParams(MATCH, MATCH));
        List<Iptv.Version> same = known == null ? new ArrayList<>() : known;
        Iptv.Version[] at = {wanted};
        movies.run(() -> {
            Iptv iptv = Iptv.get(this);
            if (known == null) {
                same.addAll(iptv.alike(wanted));
                if (!same.isEmpty()) at[0] = same.get(0);   // the source chosen for it before, or the best
            }
            List<Iptv.Episode> l = null;
            int from = Math.max(0, same.indexOf(at[0]));
            for (int k = from; l == null || l.isEmpty(); k++) {
                if (k > from && (!auto || k >= same.size())) break;
                if (k < same.size()) at[0] = same.get(k);
                try { l = iptv.episodes(at[0]); } catch (Exception e) { l = null; }
            }
            return l == null ? new ArrayList<Iptv.Episode>() : l;
        }, list -> {
            if (isFinishing() || !showOpen || ask != showLoads) return;
            Iptv.Version show = at[0];
            TvUi.Chip fonte = null;
            if (same.size() > 1) {
                fonte = ui.chip("Fonte: " + show.source.name + "  ·  " + same.size() + " opções", false, null);
                fonte.setOnClickListener(v -> ChannelMenu.sources(this, Iptv.display(show), "A que você escolher fica valendo para esta série.",
                        ChannelMenu.labels(same), same.indexOf(show), k -> {
                            Iptv.get(this).pick(same.get(k));
                            openShow(same.get(k), same, false);
                        }));
            }
            if (list == null || list.isEmpty()) {
                wait.setText("“" + show.source.name + "” não mandou os episódios agora." + (fonte == null ? "" : " Escolha outra em Fonte."));
                if (fonte != null) { col.addView(fonte, ui.margins(WRAP, WRAP, 0, 18, 0, 0)); fonte.requestFocus(); }
                return;
            }
            // Where each episode was left, in any of the lists: season:number → its key.
            java.util.Map<String, String> left = new java.util.LinkedHashMap<>();
            leftOf(same, left);
            content.removeAllViews();
            content.addView(showPage(show, same, list, left, fonte), new FrameLayout.LayoutParams(MATCH, MATCH));
            enter.requestFocus();
        });
    }

    /** Back from the player: an episode left in the middle says so. */
    private Runnable freshShow;

    /** The episodes of a show left in the middle, newest first: "season:number" → what it was saved with (from any list). */
    private void leftOf(List<Iptv.Version> same, java.util.Map<String, String> left) {
        left.clear();
        for (org.json.JSONObject o : PlayerActivity.Resume.list(this, 100)) {
            String k = o.optString("key");
            int[] n = PlayerActivity.Resume.episode(o);
            for (Iptv.Version x : same) if (n != null && k.startsWith(Iptv.keyOf(x)) && !left.containsKey(n[0] + ":" + n[1])) left.put(n[0] + ":" + n[1], k);
        }
    }

    /** Seasons on the left, episodes on the right; it opens on the episode you were watching. */
    private View showPage(Iptv.Version show, List<Iptv.Version> same, List<Iptv.Episode> all, java.util.Map<String, String> left, TvUi.Chip fonte) {
        String prefix = Iptv.keyOf(show), title = Iptv.display(show);
        List<Integer> seasons = new ArrayList<>();
        for (Iptv.Episode e : all) if (!seasons.contains(e.season)) seasons.add(e.season);
        // Left in the middle most recently (the list comes newest first).
        int[] on = null;
        for (String k : left.keySet()) { on = new int[] {Integer.parseInt(k.split(":")[0]), Integer.parseInt(k.split(":")[1])}; break; }
        List<Iptv.Episode> shown = new ArrayList<>();
        java.util.Map<Integer, String> notes = new java.util.HashMap<>();
        Grid[] both = new Grid[2];
        Cells.Names episodes = new Cells.Names(ui) {
            @Override public String name(int i) {
                Iptv.Episode e = shown.get(i);
                return e.number + "   " + (e.title.isEmpty() ? "Episódio " + e.number : e.title);
            }
            @Override String note(int i) {
                String had = notes.get(i);
                if (had != null) return had;
                Iptv.Episode e = shown.get(i);
                String was = left.get(e.season + ":" + e.number);
                int at = PlayerActivity.Resume.position(MoviesActivity.this, was == null ? prefix + e.id : was);
                String n = at > 0 ? "continuar" : e.seconds >= 60 ? e.seconds / 60 + " min" : "";
                notes.put(i, n);
                return n;
            }
            @Override public void open(int i) {
                Iptv.Episode e = shown.get(i);
                String key = prefix + e.id, was = left.get(e.season + ":" + e.number);
                PlayerActivity.Resume.move(MoviesActivity.this, was, key);   // left in another list: goes on from there
                PlayerActivity.play(MoviesActivity.this, Iptv.episodeUrl(e), title, e.subtitle(), key, show.icon, "tv", 0, Iptv.after(all, all.indexOf(e), title, prefix), show.tag());
            }
        };
        Cells.Names names = new Cells.Names(ui) {
            @Override public String name(int i) { return "Temporada " + seasons.get(i); }
            @Override public void open(int i) { both[1].requestFocus(); }
            @Override public void focused(int i) {
                if (i == picked) return;
                picked = i;
                shown.clear();
                notes.clear();
                for (Iptv.Episode e : all) if (e.season == seasons.get(i)) shown.add(e);
                episodes.changed();
                both[1].items(shown.size());
            }
        };
        Grid rail = both[0] = names.grid = new Grid(ui, 1, 340, 56, 0, 6, names).pad(0, 6, 40);
        Grid grid = both[1] = episodes.grid = new Grid(ui, 1, 1360, 72, 0, 8, episodes).pad(12, 6, 40);
        rail.items(seasons.size());
        int season = on == null ? 0 : Math.max(0, seasons.indexOf(on[0]));
        rail.ready(season);
        names.focused(season);
        for (int i = 0; on != null && i < shown.size(); i++) if (shown.get(i).season == on[0] && shown.get(i).number == on[1]) grid.ready(i);
        rail.right = grid::requestFocus;
        grid.left = rail::requestFocus;
        rail.up = grid.up = fonte == null ? this::toPill : () -> fonte.requestFocus();
        LinearLayout page = ui.column();
        LinearLayout head = ui.row();
        TextView name = ui.line(title, 36, Ui.semibold, ui.ink, 1);
        name.setMaxWidth(ui.px(1150));
        head.addView(name);
        if (fonte != null) head.addView(fonte, ui.margins(WRAP, WRAP, 28, 0, 0, 0));
        page.addView(head, ui.margins(MATCH, ui.px(56), 0, 0, 0, 18));
        LinearLayout body = ui.row();
        body.setGravity(Gravity.TOP);
        body.addView(rail, ui.margins(ui.px(340), MATCH, 0, 0, 32, 0));
        body.addView(grid, new LinearLayout.LayoutParams(0, MATCH, 1));
        page.addView(body, new LinearLayout.LayoutParams(MATCH, 0, 1));
        // Back from the player, maybe some episodes later: the one left in the middle is selected.
        freshShow = () -> {
            leftOf(same, left);
            notes.clear();
            if (!left.isEmpty()) {
                String[] n = left.keySet().iterator().next().split(":");
                int s = seasons.indexOf(Integer.parseInt(n[0]));
                if (s >= 0 && s != names.picked) { rail.select(s); names.focused(s); }
                for (int i = 0; i < shown.size(); i++) if (String.valueOf(shown.get(i).number).equals(n[1]) && String.valueOf(shown.get(i).season).equals(n[0])) grid.select(i);
            }
            grid.invalidate();
        };
        enter = grid;
        lastInside = null;
        return page;
    }

    @Override public void onBackPressed() {
        if (showOpen) {
            showOpen = false;
            rebuild();
            if (browser != null) browser.enter();   // to the show it was opened from
            return;
        }
        // Back climbs: from the tab to the pill, from the pill to the home screen.
        View f = getCurrentFocus();
        if (f != null && inContent(f)) { toPill(); return; }
        goHome();
    }

    /** A poster card for an IPTV item (its own picture and name). */
    private View iptvCard(Iptv.Version v, int w, boolean showSource) {
        LinearLayout box = ui.column();
        FrameLayout pic = new FrameLayout(this);
        pic.setFocusable(true);
        pic.setClickable(true);
        pic.setBackground(TvUi.round(ui.dark ? 0xFF2A2D35 : 0xFFCDD1D8, 16 * ui.k));
        pic.setClipToOutline(true);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Img.into(img, v.icon, w);
        pic.addView(img, new FrameLayout.LayoutParams(MATCH, MATCH));
        TextView fallback = ui.line(Iptv.display(v), 18, Ui.semibold, ui.dim, 4);
        fallback.setGravity(Gravity.CENTER);
        fallback.setPadding(ui.px(12), 0, ui.px(12), 0);
        if (v.icon.isEmpty()) pic.addView(fallback, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER));
        if (!v.quality.isEmpty()) {
            TextView q = ui.text(v.quality, 13, Ui.semibold, 0xFFFFFFFF);
            q.setPadding(ui.px(8), ui.px(5), ui.px(8), ui.px(5));
            q.setBackground(TvUi.round(0xC7000000, 8 * ui.k));
            FrameLayout.LayoutParams qp = new FrameLayout.LayoutParams(WRAP, WRAP);
            qp.setMargins(ui.px(10), ui.px(10), 0, 0);
            pic.addView(q, qp);
        }
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(16 * ui.k);
        ring.setStroke(ui.px(5), 0xFFFFFFFF);
        pic.setOnFocusChangeListener((x, f) -> {
            pic.setForeground(f ? ring : null);
            TvUi.grow(pic, f, 1.08f);
        });
        pic.setOnClickListener(x -> openIptv(v));
        box.addView(pic, TvUi.lp(w, Math.round(w * 1.5f)));
        box.addView(ui.line(Iptv.name(v), 20, Ui.semibold, ui.ink, 1), ui.margins(w, WRAP, 0, 10, 0, 0));
        String meta = v.audio + (showSource ? (v.audio.isEmpty() ? "" : " · ") + v.source.name : "");
        box.addView(ui.line(meta, 17, Ui.medium, ui.dim, 1), ui.margins(w, WRAP, 0, 3, 0, 0));
        return box;
    }

    private static final java.util.concurrent.ExecutorService LISTS = java.util.concurrent.Executors.newSingleThreadExecutor();

    /** Reads your lists off the main thread; its own queue, so it never waits for the network. */
    private <T> void fromLists(java.util.concurrent.Callable<T> work, Movies.Callback<T> done) {
        LISTS.execute(() -> {
            T r = null;
            try { r = work.call(); } catch (Exception e) { AppLog.w("lists: " + e.getMessage()); }
            T got = r;
            handler.post(() -> done.done(got));
        });
    }

    /** Where you were in Filmes and in Séries: {category, item}, for coming back to the same place. */
    private final java.util.Map<String, Object[]> places = new java.util.HashMap<>();

    /** Your lists' films or shows: the categories on the left, all of the category's titles on the right. */
    private final class IptvBrowser {
        final LinearLayout view = ui.row();
        private final String kind;
        private final TextView title = ui.line("", 30, Ui.semibold, ui.ink, 1), count = ui.text("", 21, Ui.medium, ui.dim);
        private final Iptv iptv = Iptv.get(MoviesActivity.this);
        private final List<String[]> cats = new ArrayList<>();
        private List<Iptv.Version> items = new ArrayList<>();
        private String shown;      // the category on the right (its key)
        private int asked, generation = -1, changes = -1, shelves;   // `shelves`: how many shortcuts come before the categories
        private final java.util.Map<String, org.json.JSONObject> left = new java.util.HashMap<>();   // left in the middle, by list:item
        private boolean many;      // more than one list: each title says which one it's from
        private final Cells.Names names = new Cells.Names(ui) {
            @Override public String name(int i) { return cats.get(i)[1]; }
            @Override public void open(int i) { enter(); }
            @Override public void focused(int i) { pick(i, 160); }
        };
        private final Cells.Posters posters = new Cells.Posters(ui) {
            @Override public String name(int i) { return Iptv.name(items.get(i)); }
            @Override String image(int i) { return items.get(i).icon; }
            @Override String badge(int i) { return items.get(i).quality; }
            @Override String meta(int i) {
                Iptv.Version v = items.get(i);
                org.json.JSONObject o = Iptv.CONTINUE.equals(shown) ? left.get(v.tag()) : null;
                if (o != null) {
                    int[] n = PlayerActivity.Resume.episode(o);
                    int min = Math.max(1, (o.optInt("dur") - o.optInt("pos")) / 60_000);
                    return (n == null ? "" : "T" + n[0] + ":E" + n[1] + " · ") + "faltam " + min + " min";
                }
                StringBuilder b = new StringBuilder(v.year);
                for (String x : new String[] {v.audio, many ? v.source.name : ""}) if (!x.isEmpty()) b.append(b.length() == 0 ? "" : " · ").append(x);
                return b.toString();
            }
            @Override float seen(int i) {
                org.json.JSONObject o = left.get(items.get(i).tag());
                return o == null || o.optInt("dur") <= 0 ? 0 : o.optInt("pos") / (float) o.optInt("dur");
            }
            @Override public void open(int i) { openIptv(items.get(i)); }
            @Override public boolean hold(int i) {
                Iptv.Version v = items.get(i);
                ChannelMenu.title(MoviesActivity.this, v, left.containsKey(v.tag()), () -> openIptv(v), () -> refresh());
                return true;
            }
            @Override public void focused(int i) { places.put(kind, new Object[] {shown, i}); }
        };
        final Grid rail = names.grid = new Grid(ui, 1, 340, 56, 0, 6, names).pad(0, 6, 40);
        final Grid grid = posters.grid = new Grid(ui, 6, 205, Cells.Posters.tall(205), 26, 26, posters).pad(12, 20, 40);

        IptvBrowser(String kind) {
            this.kind = kind;
            view.setGravity(Gravity.TOP);
            view.setClipChildren(false);
            rail.right = this::enter;
            grid.left = rail::requestFocus;
            rail.up = grid.up = MoviesActivity.this::toPill;
            LinearLayout right = ui.column();
            right.setClipChildren(false);
            LinearLayout head = ui.row();
            head.addView(title);
            head.addView(count, ui.margins(WRAP, WRAP, 16, 0, 0, 0));
            right.addView(head, ui.margins(MATCH, WRAP, 12, 4, 0, 6));
            right.addView(grid, new LinearLayout.LayoutParams(MATCH, 0, 1));
            view.addView(rail, ui.margins(ui.px(340), MATCH, 0, 0, 32, 0));
            view.addView(right, new LinearLayout.LayoutParams(0, MATCH, 1));
            update();
        }

        /** The lists changed (or the first look): the same category and title stay selected. */
        void update() {
            if (generation == iptv.generation() && changes == PlayerActivity.Resume.changes && !cats.isEmpty()) return;
            refresh();
        }

        /** Reads it all again, keeping the category and the title under the remote. */
        private void refresh() {
            generation = iptv.generation();
            changes = PlayerActivity.Resume.changes;
            left.clear();
            for (org.json.JSONObject o : PlayerActivity.Resume.list(MoviesActivity.this, 200))
                if (kind.equals(o.optString("kind")) && !left.containsKey(Iptv.resumeTag(o))) left.put(Iptv.resumeTag(o), o);
            boolean inside = grid.isFocused();
            many = iptv.sources().size() > 1;
            cats.clear();
            List<String[]> own = iptv.mergedCategories(kind);
            if (!own.isEmpty()) cats.addAll(iptv.shelves(kind));
            shelves = cats.size();
            cats.addAll(own);
            names.changed();
            if (cats.isEmpty()) {
                rail.items(0);
                grid.items(0);
                title.setText(iptv.loading() ? "Baixando o catálogo…" : "Nada por aqui");
                count.setText(iptv.loading() ? "os " + (kind.equals("tv") ? "títulos das séries" : "filmes") + " aparecem assim que chegarem"
                        : "sua lista não trouxe " + (kind.equals("tv") ? "séries" : "filmes"));
                return;
            }
            Object[] was = places.get(kind);
            int at = 0;
            for (int i = 0; was != null && i < cats.size(); i++) if (cats.get(i)[0].equals(was[0])) at = i;
            rail.clear();
            rail.section(null, null, shelves);
            rail.section(shelves > 0 ? "Categorias" : null, null, cats.size() - shelves);
            rail.ready(at);
            names.picked = at;
            shown = null;
            // The category went away (the last favourite, the last one to continue): the remote moves to the names.
            if (inside && was != null && !cats.get(at)[0].equals(was[0])) rail.requestFocus();
            pick(at, 0);
        }

        private final Runnable load = new Runnable() {
            @Override public void run() {
                int ask = ++asked, at = names.picked;
                String key = cats.get(at)[0];
                fromLists(() -> key.startsWith("*") ? iptv.shelf(kind, key) : iptv.mergedCategory(kind, key), list -> {
                    if (ask != asked || list == null) return;
                    boolean same = key.equals(shown);
                    shown = key;
                    items = list;
                    posters.changed();
                    title.setText(cats.get(at)[1]);
                    count.setText(String.format(Ui.locale(), "%,d", list.size()) + (kind.equals("tv") ? (list.size() == 1 ? " série" : " séries") : list.size() == 1 ? " filme" : " filmes"));
                    grid.items(list.size());
                    Object[] was = places.get(kind);
                    if (was != null && key.equals(was[0])) grid.ready((Integer) was[1]);
                    else if (!same) places.put(kind, new Object[] {key, 0});
                    if (entering) { entering = false; grid.requestFocus(); }
                });
            }
        };

        /** Shows a category, a moment after the arrows stop on it (going down the names doesn't load each one). */
        private void pick(int i, int wait) {
            if (i == names.picked && shown != null) return;
            names.picked = i;
            handler.removeCallbacks(load);
            handler.postDelayed(load, wait);
        }

        private boolean entering;   // ▶ before the category's titles were there: the selection follows them

        private void enter() {
            if (cats.isEmpty()) return;
            if (shown != null && shown.equals(cats.get(names.picked)[0])) { if (grid.count() > 0) grid.requestFocus(); return; }
            entering = true;
            handler.removeCallbacks(load);
            load.run();
        }
    }

    // MARK: - Search: TMDB and your IPTV lists

    private final class Search {
        final LinearLayout view = ui.column();
        private final LinearLayout results = ui.column();
        private int generation;
        private final Runnable run = this::run;
        private final android.widget.EditText box = field("Um filme, série, ator, canal ou gênero (ex.: filmes de suspense)…", "", false);

        Search() {
            box.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
            box.setId(View.generateViewId());
            int at = tabIds.indexOf(T_SEARCH);
            if (at >= 0) tabs.get(at).setNextFocusDownId(box.getId());   // down from the tab: the field, not the microphone
            // The field takes the whole width and the microphone sits at the right edge, in line with the round buttons above.
            LinearLayout bar = ui.row();
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setClipChildren(false);   // the focused microphone grows past its box
            view.setClipChildren(false);
            box.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 28 * ui.k);
            LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(0, ui.px(84), 1);
            bar.addView(box, boxLp);
            search = this;
            MicView talk = new MicView(MoviesActivity.this, false);
            talk.restBg = ui.chip;
            talk.restInk = ui.ink;
            talk.focusBg = ui.focus;
            talk.focusInk = ui.focusText;
            talk.setContentDescription("Buscar por voz");
            talk.setOnClickListener(x -> listenNow());
            bar.addView(talk, ui.margins(ui.px(84), ui.px(84), 20, 0, 0, 0));
            view.addView(bar, ui.margins(MATCH, WRAP, 12, 14, 0, 26));   // 12 on the left: the results below sit that far in, for their focus room
            box.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
                @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
                @Override public void afterTextChanged(android.text.Editable e) { handler.removeCallbacks(run); handler.postDelayed(run, 600); }
            });
            box.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
            box.setOnEditorActionListener((v, a, e) -> { handler.removeCallbacks(run); run(); return false; });
            ScrollView sv = new ScrollView(MoviesActivity.this);
            sv.setVerticalScrollBarEnabled(false);
            sv.setClipToPadding(false);
            sv.setClipChildren(false);
            sv.setPadding(0, 0, 0, ui.px(60));
            results.setClipChildren(false);
            sv.addView(results);
            view.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1));
            hints();
        }

        /** Nothing typed yet: how to ask, with examples that search when you press OK. */
        private void hints() {
            results.addView(ui.text("Aperte o microfone do controle e fale, ou OK no campo para digitar.", 30, Ui.medium, ui.dim),
                    ui.margins(WRAP, WRAP, 0, 0, 0, 10));
            results.addView(ui.text("Dá para pedir por nome ou por tipo. Experimente:", 24, Ui.medium, ui.faint), ui.margins(WRAP, WRAP, 0, 0, 0, 30));
            String[][] rows = {
                {"Duna", "Wagner Moura", "SporTV", "Netflix"},
                {"filmes de suspense", "séries de terror", "comédia dos anos 90"},
                {"ação brasileiro", "lançamentos de ficção", "documentários da Netflix"}};
            for (String[] row : rows) {
                LinearLayout line = ui.row();
                line.setClipChildren(false);
                for (String a : row) {
                    TvUi.Chip c = ui.new Chip(a, 27, false);
                    c.setOnClickListener(v -> { box.setText(a); box.setSelection(a.length()); handler.removeCallbacks(run); run(); });
                    line.addView(c, ui.margins(WRAP, WRAP, 0, 0, 18, 0));
                }
                results.addView(line, ui.margins(WRAP, WRAP, 0, 0, 0, 24));
            }
        }

        void listenNow() {
            listen(text -> {
                String pick = pickHeard(text);
                box.setText(pick);
                box.setSelection(pick.length());
                handler.removeCallbacks(run);
                run();
            });
        }

        /**
         * Of what the microphone thought it heard ("Dona", "Duna", "Luna"), the first that is something on your lists
         * (a channel, a movie or show, a kind of title); else the most likely one.
         */
        private String pickHeard(String first) {
            Iptv iptv = Iptv.get(MoviesActivity.this);
            Lineup lineup = Lineup.ready(MoviesActivity.this);
            List<String> heard = new ArrayList<>(Voice.heardAlso);
            // Best: a guess that is a whole title of your lists ("Duna"), a kind of title, or a channel's name.
            for (String a : heard) if (iptv.hasTitle(a) || Ask.understand(a) != null || (lineup != null && !lineup.search(a, 1).isEmpty())) return a;
            // Then: one that is part of a title ("Bruna" is in "Bruna Surfistinha").
            for (String a : heard) if (!iptv.search(a, 1).isEmpty()) return a;
            return first;
        }

        /**
         * "Você quis dizer: Duna · Luna": the microphone's other guesses, and titles of your lists that sound like
         * what was heard ("Bruna" → "Duna"), one OK away.
         */
        private void heardAlso(String q, int gen) {
            List<String> others = new ArrayList<>();
            boolean ours = false;
            for (String a : Voice.heardAlso) {
                if (a.equalsIgnoreCase(q)) ours = true;
                else if (others.size() < 3) others.add(a);
            }
            if (!ours) others.clear();
            LinearLayout line = ui.row();
            line.setClipChildren(false);
            line.addView(ui.text("Você quis dizer:", 19, Ui.medium, ui.dim), ui.margins(WRAP, WRAP, 4, 0, 14, 0));
            line.setVisibility(others.isEmpty() ? View.GONE : View.VISIBLE);
            for (String a : others) addGuess(line, a);
            results.addView(line, 0, ui.margins(WRAP, WRAP, 0, 4, 0, 14));
            // Titles of your lists that sound like it, when it isn't a title itself (off the main thread: it goes
            // through every title).
            Iptv iptv = Iptv.get(MoviesActivity.this);
            if (iptv.hasTitle(q) || Ask.understand(q) != null) return;
            movies.run(() -> iptv.soundsLike(q, 4), like -> {
                if (gen != generation || like == null) return;
                for (String t : like) {
                    boolean dup = false;
                    for (String o : others) if (Iptv.normalize(o).equals(Iptv.normalize(t))) dup = true;
                    if (dup || others.size() >= 6) continue;
                    others.add(t);
                    addGuess(line, t);
                }
                if (!others.isEmpty()) line.setVisibility(View.VISIBLE);
            });
        }

        private void addGuess(LinearLayout line, String a) {
            TvUi.Chip c = ui.chip(a, false, null);
            c.setOnClickListener(v -> { box.setText(a); box.setSelection(a.length()); handler.removeCallbacks(run); run(); });
            line.addView(c, ui.margins(WRAP, WRAP, 0, 0, 10, 0));
        }

        private void run() {
            String q = box.getText().toString().trim();
            int gen = ++generation;
            results.removeAllViews();
            if (q.length() < 2) { hints(); return; }
            heardAlso(q, gen);
            // What the words mean decides the order: a channel group ("jogos de hoje"), a team ("Galo"), a channel's
            // name, or a title. Sections say what they are: Ao vivo agora, Filmes / Séries nas suas listas, Pessoas,
            // Fora das suas listas.
            Iptv iptv = Iptv.get(MoviesActivity.this);
            Lineup lineup = Lineup.ready(MoviesActivity.this);
            if (lineup == null && iptv.connected()) {
                movies.run(() -> Lineup.get(MoviesActivity.this), l -> { if (gen == generation && l != null) run(); });
            }
            String group = lineup == null ? null : Lineup.groupFor(q);
            if (group != null && !lineup.group(group).isEmpty()) {
                List<Lineup.Channel> g = lineup.group(group);
                final String gname = group;
                results.addView(channelRow("Ao vivo agora · " + group, g.size() + (g.size() == 1 ? " canal" : " canais") + " nas suas listas",
                        g.subList(0, Math.min(20, g.size())), group, () -> openLive(gname)));
            }
            boolean games = addGames(q);
            // A kind of title ("filmes de suspense", "séries de terror", "comédia dos anos 90"): titles of that kind,
            // with your settings, instead of looking for the words in names.
            // ("documentários", "infantil": the channels above, then the titles of that kind.)
            Ask ask = !games ? Ask.understand(q) : null;
            if (ask != null) { askRows(ask, gen); return; }
            List<Lineup.Channel> chans = lineup == null || group != null ? new ArrayList<>() : lineup.search(q, 16);
            List<Iptv.Version> mine = iptv.search(q, 30);
            List<Iptv.Version> films = new ArrayList<>(), shows = new ArrayList<>();
            for (Iptv.Version v : mine) (v.kind.equals("tv") ? shows : films).add(v);
            boolean channelFirst = !chans.isEmpty() && (games || Lineup.norm(chans.get(0).name).startsWith(Lineup.norm(q)));
            View chanRow = chans.isEmpty() ? null : channelRow("Ao vivo agora", "canais com “" + q + "”", chans, "Busca", null);
            if (chanRow != null && channelFirst) results.addView(chanRow);
            iptvRow("Filmes nas suas listas", films);
            iptvRow("Séries nas suas listas", shows);
            if (chanRow != null && !channelFirst) results.addView(chanRow);
            if (group != null || (games && mine.isEmpty())) return;   // a group or a team: no need for the catalog
            if (Lite.tmdbKey().trim().isEmpty()) {   // light mode or no key: only your lists and channels
                if (results.getChildCount() == 0) results.addView(ui.text("Nada encontrado para “" + q + "”.", 21, Ui.medium, ui.dim), ui.margins(WRAP, WRAP, 4, 20, 0, 0));
                return;
            }
            TextView wait = ui.text("Buscando no catálogo…", 21, Ui.medium, ui.dim);
            results.addView(wait, ui.margins(WRAP, WRAP, 4, 20, 0, 0));
            String said = Speech.clean(q).isEmpty() ? q : Speech.clean(q);
            movies.run(() -> movies.searchEverything(said), found -> {
                if (gen != generation) return;
                results.removeView(wait);
                if (found == null) return;
                // A name said or typed is most often a title: titles whose name is exactly it first, people after
                // (the catalog's search is loose: "Duna" also brings a "Bruna").
                String exact = Iptv.normalize(said);
                List<Movies.Title> others = new ArrayList<>(), first = new ArrayList<>();
                for (Movies.Title t : found.titles) {
                    if (iptv.has(t)) continue;
                    (Iptv.normalize(t.name).equals(exact) || Iptv.normalize(t.original).equals(exact) || Iptv.normalize(t.name).startsWith(exact + " ") ? first : others).add(t);
                }
                others.addAll(0, first);
                boolean person = false;
                for (Movies.Person p : found.people) if (Iptv.normalize(p.name).startsWith(exact)) person = true;
                if (person && !found.people.isEmpty()) peopleRow(found.people);
                if (others.isEmpty()) {
                    if (!person && !found.people.isEmpty()) peopleRow(found.people);
                    if (results.getChildCount() == 0) results.addView(ui.text("Nada encontrado para “" + q + "”.", 21, Ui.medium, ui.dim), ui.margins(WRAP, WRAP, 4, 20, 0, 0));
                    return;
                }
                LinearLayout head = ui.row();
                head.addView(ui.text("Fora das suas listas", 28, Ui.semibold, ui.ink));
                head.addView(ui.text("veja em qual streaming está", 20, Ui.medium, ui.dim), ui.margins(WRAP, WRAP, 14, 0, 0, 0));
                results.addView(head, ui.margins(WRAP, WRAP, 4, 20, 0, 14));
                LinearLayout grid = ui.column();
                grid.setClipChildren(false);
                grid.setPadding(ui.px(10), ui.px(10), 0, 0);
                int w = ui.px(178);
                LinearLayout r = null;
                for (int i = 0; i < others.size(); i++) {
                    if (i % 8 == 0) {
                        r = ui.row();
                        r.setGravity(Gravity.TOP);
                        r.setClipChildren(false);
                        grid.addView(r, ui.margins(WRAP, WRAP, 0, 0, 0, 30));
                    }
                    Movies.Title t = others.get(i);
                    r.addView(ui.card(t, w, () -> TvUi.open(MoviesActivity.this, t)), ui.margins(w, WRAP, 0, 0, 24, 0));
                }
                results.addView(grid);
                if (!person && !found.people.isEmpty()) peopleRow(found.people);
            });
        }

        /** The results of a search by kind: your lists' own category, then what's on your lists, your streaming, the best rated. */
        private void askRows(Ask a, int gen) {
            Iptv iptv = Iptv.get(MoviesActivity.this);
            String label = a.label();
            int min = movies.minRating();
            results.addView(ui.text("Entendi: " + label + (min > 0 ? " · nota " + min + "+" : "") + " · sem os gêneros que você evita",
                    19, Ui.medium, ui.dim), ui.margins(WRAP, WRAP, 4, 0, 0, 10));
            // The providers' own categories with that name ("SUSPENSE", "Filmes | Terror").
            if (a.services.isEmpty() && iptv.connected()) {
                for (String g : a.genres) {
                    String word = Lineup.norm(Movies.genreName(g)).split(" ")[0];
                    for (String kind : a.kinds()) {
                        for (String[] c : iptv.mergedCategories(kind)) {
                            if (!(" " + c[0] + " ").contains(" " + word)) continue;
                            List<Iptv.Version> items = iptv.mergedCategory(kind, c[0]);
                            if (items.isEmpty()) continue;
                            iptvRow("Categoria “" + c[1] + "” das suas listas", items.subList(0, Math.min(40, items.size())));
                            break;
                        }
                    }
                }
            }
            TextView wait = ui.text("Procurando " + label.toLowerCase(Ui.locale()) + "…", 21, Ui.medium, ui.dim);
            results.addView(wait, ui.margins(WRAP, WRAP, 4, 20, 0, 0));
            movies.run(() -> {
                List<Movies.Title> onLists = new ArrayList<>(), streaming = new ArrayList<>(), best = new ArrayList<>();
                if (a.services.isEmpty()) {
                    if (iptv.connected()) for (Movies.Title t : movies.ask(a, "lists")) if (iptv.has(t)) onLists.add(t);
                    for (Movies.Title t : movies.ask(a, "best")) {
                        boolean dup = false;
                        for (Movies.Title x : onLists) if (x.id == t.id && x.kind.equals(t.kind)) { dup = true; break; }
                        if (!dup) best.add(t);
                    }
                }
                streaming.addAll(movies.ask(a, "streaming"));
                return new Object[] {onLists, streaming, best};
            }, got -> {
                if (gen != generation) return;
                results.removeView(wait);
                if (got == null) {
                    results.addView(ui.text("Não deu para buscar agora (sem internet ou sem a chave do TMDB).", 21, Ui.medium, ui.dim), ui.margins(WRAP, WRAP, 4, 20, 0, 0));
                    return;
                }
                @SuppressWarnings("unchecked") List<Movies.Title> onLists = (List<Movies.Title>) got[0], streaming = (List<Movies.Title>) got[1], best = (List<Movies.Title>) got[2];
                if (!onLists.isEmpty()) results.addView(posterRow(label + " nas suas listas", "dá para assistir agora", onLists, false));
                if (!streaming.isEmpty()) results.addView(posterRow(label + " no seu streaming", a.services.isEmpty() ? "nos serviços que você assina" : "", streaming, false));
                if (!best.isEmpty()) results.addView(posterRow("Mais " + label.toLowerCase(Ui.locale()) + " bem avaliados", "veja onde assistir nos detalhes", best, false));
                if (onLists.isEmpty() && streaming.isEmpty() && best.isEmpty())
                    results.addView(ui.text("Nada de " + label.toLowerCase(Ui.locale()) + " com nota " + min + "+. Dá para baixar a nota mínima em Ajustes.", 21, Ui.medium, ui.dim), ui.margins(WRAP, WRAP, 4, 20, 0, 0));
            });
        }

        private void iptvRow(String title, List<Iptv.Version> items) {
            if (items.isEmpty()) return;
            results.addView(ui.text(title, 28, Ui.semibold, ui.ink), ui.margins(WRAP, WRAP, 4, 10, 0, 14));
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(MoviesActivity.this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setClipChildren(false);
            hs.setClipToPadding(false);
            hs.setPadding(ui.px(10), ui.px(16), ui.px(60), ui.px(20));
            LinearLayout line = ui.row();
            line.setGravity(Gravity.TOP);
            line.setClipChildren(false);
            boolean many = Iptv.get(MoviesActivity.this).sources().size() > 1;
            for (Iptv.Version v : items) line.addView(iptvCard(v, ui.px(160), many), ui.margins(ui.px(160), WRAP, 0, 0, 22, 0));
            hs.addView(line);
            results.addView(hs);
        }

        /** Pessoas: actors and directors (round photos); OK opens their page with what's on your lists. */
        private void peopleRow(List<Movies.Person> people) {
            results.addView(ui.text("Pessoas", 28, Ui.semibold, ui.ink), ui.margins(WRAP, WRAP, 4, 20, 0, 14));
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(MoviesActivity.this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setClipChildren(false);
            hs.setClipToPadding(false);
            hs.setPadding(ui.px(10), ui.px(14), ui.px(60), ui.px(20));
            LinearLayout line = ui.row();
            line.setGravity(Gravity.TOP);
            line.setClipChildren(false);
            for (Movies.Person p : people) {
                if (line.getChildCount() >= 10) break;
                LinearLayout box = ui.column();
                box.setGravity(Gravity.CENTER_HORIZONTAL);
                box.setFocusable(true);
                box.setClickable(true);
                ImageView img = new ImageView(MoviesActivity.this);
                img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                img.setBackground(TvUi.round(ui.chip, 80 * ui.k));
                img.setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override public void getOutline(View v, android.graphics.Outline o) { o.setOval(0, 0, v.getWidth(), v.getHeight()); }
                });
                img.setClipToOutline(true);
                Img.into(img, Img.tmdb(p.photo, "w185"), ui.px(140));
                box.addView(img, new LinearLayout.LayoutParams(ui.px(140), ui.px(140)));
                TextView name = ui.line(p.name, 18, Ui.semibold, ui.ink, 2);
                name.setGravity(Gravity.CENTER);
                box.addView(name, ui.margins(ui.px(170), WRAP, 0, 10, 0, 0));
                TextView role = ui.text(p.role, 15, Ui.medium, ui.dim);
                box.addView(role, ui.margins(WRAP, WRAP, 0, 2, 0, 0));
                box.setOnFocusChangeListener((v, f) -> TvUi.grow(box, f, 1.08f));
                box.setOnClickListener(v -> startActivity(new android.content.Intent(MoviesActivity.this, PersonActivity.class).putExtra("id", p.id)));
                line.addView(box, ui.margins(ui.px(170), WRAP, 0, 0, 20, 0));
            }
            hs.addView(line);
            results.addView(hs);
        }

        /** A team ("Galo", "Atlético", "Cruzeiro") or F1: the game with "Onde assistir". True if it added any. */
        private boolean addGames(String q) {
            Sports.All all = HomeData.get(MoviesActivity.this).sports;
            if (all == null) return false;
            String n = " " + Lineup.norm(q) + " ";
            for (String filler : new String[] {" jogo do ", " jogo da ", " jogo de ", " jogos do ", " jogos da ", " assistir ", " o ", " a ", " ver "}) n = n.replace(filler, " ");
            n = n.trim();
            if (n.length() < 2) return false;
            boolean added = false;
            if (all.f1 != null && all.f1.current != null && (n.equals("f1") || n.startsWith("formula") || n.contains("formula 1"))) {
                Sports.F1 f = all.f1;
                f.roll(System.currentTimeMillis());
                Sports.Race race = f.current;
                Sports.Session next = null;
                long now = System.currentTimeMillis();
                for (Sports.Session ss : race.sessions) if (ss.at + 2 * 3600_000L > now) { next = ss; break; }
                String sub = f.live != null ? "AO VIVO · " + f.live.name : next != null ? next.name + " · " + Sports.when(next.at) : race.place;
                gameCard("FÓRMULA 1", race.name, sub + (f.tv.isEmpty() ? "" : " · " + android.text.TextUtils.join(", ", f.tv)), () ->
                        Watch.show(MoviesActivity.this, "Fórmula 1 · " + race.name, sub, f.tv, new ArrayList<>(), java.util.Arrays.asList("F1", "Formula 1"), "f1"));
                added = true;
            }
            for (int kind = 0; kind < 2; kind++) {
                Sports.Club club = kind == 0 ? all.soccer : all.hockey;
                if (club == null) continue;
                List<Sports.Match> matches = new ArrayList<>();
                if (club.live != null) matches.add(club.live);
                matches.addAll(club.upcoming);
                boolean ours = matchesName(n, club.label, club.me.name, club.me.abbrev, kind == 0 ? Sports.soccerFull() : "");
                int shown = 0;
                for (Sports.Match m : matches) {
                    if (shown >= 2) break;
                    if (!ours && !matchesName(n, m.home.name, m.home.abbrev, m.away.name, m.away.abbrev)) continue;
                    final int k = kind;
                    String title = m.home.name + " × " + m.away.name;
                    String sub = (m.comp.isEmpty() ? "" : m.comp + " · ") + (m.state == Sports.LIVE ? "AO VIVO" : Sports.when(m.at))
                            + " · " + (m.tv.isEmpty() ? "canal a confirmar" : android.text.TextUtils.join(", ", m.tv));
                    List<String> teams = new ArrayList<>(java.util.Arrays.asList(m.home.name, m.away.name, m.home.abbrev, m.away.abbrev, club.label));
                    List<String> usual = m.tv.isEmpty() && k == 0 ? java.util.Arrays.asList("Premiere", "SporTV", "Globo") : new ArrayList<>();
                    gameCard(m.state == Sports.LIVE ? "AO VIVO AGORA" : shown == 0 ? "PRÓXIMO JOGO" : "DEPOIS", title, sub, () ->
                            Watch.show(MoviesActivity.this, title, sub, m.tv, teams, usual, k == 0 ? "soccer" : "hockey"));
                    shown++;
                    added = true;
                }
            }
            return added;
        }

        private boolean matchesName(String q, String... names) {
            for (String name : names) {
                String n = Lineup.norm(name);
                if (n.isEmpty()) continue;
                if (n.equals(q) || (" " + n + " ").contains(" " + q + " ") || (q.length() >= 4 && (" " + q + " ").contains(" " + n + " "))) return true;
            }
            return false;
        }

        private void gameCard(String label, String title, String sub, Runnable watch) {
            LinearLayout card = ui.row();
            card.setPadding(ui.px(30), ui.px(24), ui.px(24), ui.px(24));
            card.setBackground(TvUi.round(ui.panel, 24 * ui.k));
            LinearLayout text = ui.column();
            text.addView(ui.text(label, 16, Ui.semibold, label.startsWith("AO VIVO") ? 0xFFE5252A : TvUi.ACCENT));
            text.addView(ui.line(title, 30, Ui.semibold, ui.ink, 1), ui.margins(MATCH, WRAP, 0, 8, 0, 0));
            text.addView(ui.line(sub, 19, Ui.medium, ui.dim, 1), ui.margins(MATCH, WRAP, 0, 6, 0, 0));
            card.addView(text, new LinearLayout.LayoutParams(0, WRAP, 1));
            TvUi.Chip go = ui.button("▶  Onde assistir", true, watch);
            card.addView(go, ui.margins(WRAP, WRAP, 20, 0, 0, 0));
            results.addView(card, ui.margins(ui.px(1180), WRAP, 4, 6, 0, 14));
        }
    }

    // MARK: - Voice: the TV's speech recognition (the remote's microphone)

    private Search search;

    void listen(Movies.Callback<String> done) { Voice.listen(this, done::done); }

    /** The remote's microphone: open Buscar and listen, wherever you are on this screen. */
    @Override public void voiceSearch() {
        if (tab == T_LIVE && live != null) {   // on Ao vivo: channels (of what was heard, the guess that is a channel)
            Voice.listen(this, text -> {
                Lineup l = Lineup.ready(this);
                String pick = text;
                if (l != null) for (String x : new ArrayList<>(Voice.heardAlso)) if (!l.search(x, 1).isEmpty()) { pick = x; break; }
                live.search(pick);
            });
            return;
        }
        int at = tabIds.indexOf(T_SEARCH);
        if (tab != T_SEARCH && at >= 0) { show(T_SEARCH); tabs.get(at).requestFocus(); }
        if (search != null) search.listenNow();
    }

    private long keyAt;

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        keyAt = android.os.SystemClock.uptimeMillis();
        if (Voice.isMicKey(e.getKeyCode()) && !Voice.listening()) {
            if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                AppLog.w("voice: mic key " + e.getKeyCode());
                voiceSearch();
            }
            return true;
        }
        if (tab == T_LIVE && live != null && e.getKeyCode() == android.view.KeyEvent.KEYCODE_MENU && !Watch.isOpen(this)) {
            // MENU on a channel: the same menu as holding OK; elsewhere, tests the channels on screen.
            if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                if (live.grid.isFocused()) live.menu(); else live.test();
            }
            return true;
        }
        if (settings != null && e.getAction() == android.view.KeyEvent.ACTION_DOWN && !Watch.isOpen(this) && settings.arrow(e.getKeyCode())) return true;
        if (e.getKeyCode() == android.view.KeyEvent.KEYCODE_DPAD_DOWN && e.getAction() == android.view.KeyEvent.ACTION_DOWN && !Watch.isOpen(this)) {
            View f = getCurrentFocus();
            if (f != null && !inContent(f) && inPage(f) && into()) return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /** In this screen's own page (not a sheet over it). */
    private boolean inPage(View v) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p == content.getParent()) return true;
        return false;
    }

    /** Opens Ao vivo on a group (from the search). */
    void openLive(String group) {
        int at = tabIds.indexOf(T_LIVE);
        if (at < 0) return;
        if (tab == T_LIVE && live != null) { live.open(group); return; }
        getIntent().putExtra("group", group);
        show(T_LIVE);
        tabs.get(at).requestFocus();
        if (live != null) live.open(group);
    }

    @Override public boolean onSearchRequested() { voiceSearch(); return true; }

    @Override public void onRequestPermissionsResult(int request, String[] p, int[] results) {
        super.onRequestPermissionsResult(request, p, results);
        Voice.onPermission(this, request, results);
    }
}

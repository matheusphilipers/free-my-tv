package io.freemytv;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.FocusFinder;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.freemytv.TvUi.MATCH;
import static io.freemytv.TvUi.WRAP;

/**
 * Assistir › Ajustes: the sections on the left, one at a time on the right, so every button is a few arrows away. A
 * list's download only changes its own line: the screen is never built again under the remote.
 */
final class Ajustes {
    private static final int LISTS = 0, ADD = 1, PLAY = 2, TASTE = 3, SERVICES = 4, HOME = 5, LIGHT = 6;
    private static final String[] NAMES = {"Minhas listas", "Adicionar lista", "Reprodução", "Seu gosto", "Streamings", "Tela inicial", "Modo leve"};
    /** The section last seen, for coming back to it. */
    private static int last = -1;

    final LinearLayout view;
    private final MoviesActivity a;
    private final TvUi ui;
    private final Iptv iptv;
    private final Movies movies;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Integer> sections = new ArrayList<>();
    private final Map<Integer, ScrollView> built = new HashMap<>();
    private final FrameLayout right;
    private final Cells.Names names;
    final Grid rail;
    private String lists = "";   // the lists the sections were built for

    Ajustes(MoviesActivity a, TvUi ui) {
        this.a = a;
        this.ui = ui;
        iptv = Iptv.get(a);
        movies = Movies.get(a);
        view = ui.row();
        view.setGravity(Gravity.TOP);
        view.setClipChildren(false);
        names = new Cells.Names(ui) {
            @Override public String name(int i) { return NAMES[sections.get(i)]; }
            @Override public void open(int i) { enter(); }
            @Override public void focused(int i) { show(i); }
        };
        rail = names.grid = new Grid(ui, 1, 340, 60, 0, 8, names).pad(0, 6, 40);
        rail.right = this::enter;
        rail.up = a::toPill;
        right = new FrameLayout(a);
        right.setClipChildren(false);
        view.addView(rail, ui.margins(ui.px(340), MATCH, 0, 0, 44, 0));
        view.addView(right, new LinearLayout.LayoutParams(0, MATCH, 1));
        sections();
        tick.run();
    }

    void destroy() {
        handler.removeCallbacksAndMessages(null);
        closePhone();
    }

    private String listsNow() {
        StringBuilder b = new StringBuilder();
        for (Iptv.Source s : iptv.sources()) b.append(s.id).append(',');
        return b + (iptv.removed() == null ? "" : "r");
    }

    private void sections() {
        lists = listsNow();
        sections.clear();
        built.clear();
        right.removeAllViews();
        boolean any = iptv.connected();
        if (any || iptv.removed() != null) sections.add(LISTS);
        sections.add(ADD);
        if (any) sections.add(PLAY);
        if (!Lite.on()) {
            sections.add(TASTE);
            sections.add(SERVICES);
            sections.add(HOME);
        }
        sections.add(LIGHT);
        names.changed();
        int at = Math.max(0, sections.indexOf(last));
        rail.items(sections.size());
        rail.ready(at);
        names.picked = -1;
        show(at);
    }

    /** A list came, went or moved on with its download. */
    void update() {
        if (!lists.equals(listsNow())) {
            boolean inside = right.hasFocus();
            sections();
            if (inside) rail.requestFocus();
        }
        lines();
    }

    /** Opens a section by itself (after the first list comes in, its own card). */
    static void next(boolean added) { last = added ? LISTS : last; }

    private void show(int i) {
        if (i == names.picked) return;
        names.picked = i;
        int id = sections.get(i);
        last = id;
        ScrollView s = built.get(id);
        if (s == null) built.put(id, s = page(id));
        right.removeAllViews();
        right.addView(s, new FrameLayout.LayoutParams(MATCH, MATCH));
        rail.invalidate();
        lines();
    }

    /**
     * The arrows inside a section stay in it: ▼ on the last button only shows what's left of the page, ▲ on the first
     * goes up to the pill, ◀ on the first of a line returns to the sections. True if there was nothing more to do.
     */
    boolean arrow(int key) {
        View f = right.findFocus();
        if (f == null) return false;
        int dir = key == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : key == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN
                : key == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : key == KeyEvent.KEYCODE_DPAD_RIGHT ? View.FOCUS_RIGHT : 0;
        if (dir == 0) return false;
        if (f instanceof EditText && (dir == View.FOCUS_LEFT || dir == View.FOCUS_RIGHT)) {   // along what's typed first
            int at = ((EditText) f).getSelectionStart();
            if (dir == View.FOCUS_LEFT ? at > 0 : at < ((EditText) f).length()) return false;
        }
        View next = FocusFinder.getInstance().findNextFocus(right, f, dir);
        if (next != null) { next.requestFocus(); return true; }
        ScrollView s = (ScrollView) right.getChildAt(0);
        if (dir == View.FOCUS_DOWN) s.smoothScrollBy(0, ui.px(400));
        else if (dir == View.FOCUS_LEFT) rail.requestFocus();
        else if (dir == View.FOCUS_UP) {
            s.smoothScrollTo(0, 0);
            a.toPill();
        }
        return true;
    }

    /** ▶: the section's first button. */
    private void enter() {
        ScrollView s = built.get(sections.get(names.picked));
        if (s != null) s.requestFocus(View.FOCUS_DOWN);
    }

    private ScrollView page(int id) {
        ScrollView s = new ScrollView(a);
        s.setVerticalScrollBarEnabled(false);
        s.setClipToPadding(false);
        s.setClipChildren(false);   // a focused button grows past the edge
        s.setPadding(ui.px(12), 0, ui.px(12), ui.px(60));
        LinearLayout col = ui.column();
        col.addView(ui.text(NAMES[id], 36, Ui.semibold, ui.ink), ui.margins(WRAP, WRAP, 0, 6, 0, 0));
        switch (id) {
            case LISTS: lists(col); break;
            case ADD: add(col); break;
            case PLAY: play(col); break;
            case TASTE: taste(col); break;
            case SERVICES: services(col); break;
            case HOME: home(col); break;
            default: light(col); break;
        }
        s.addView(col);
        return s;
    }

    // MARK: - Pieces

    private void about(LinearLayout col, String text) {
        TextView t = ui.text(text, 23, Ui.medium, ui.dim);
        t.setLineSpacing(ui.px(6), 1);
        col.addView(t, ui.margins(ui.px(1100), WRAP, 0, 10, 0, 10));
    }

    private void label(LinearLayout col, String text) {
        col.addView(ui.text(text, 22, Ui.semibold, ui.dim), ui.margins(WRAP, WRAP, 0, 22, 0, 14));
    }

    interface Pick { void at(int i); }

    /** One of a few: the chosen one is marked. */
    private void choice(LinearLayout col, String title, String[] options, int now, Pick pick) {
        label(col, title);
        LinearLayout r = ui.row();
        List<TvUi.Chip> chips = new ArrayList<>();
        for (int i = 0; i < options.length; i++) {
            final int k = i;
            TvUi.Chip c = ui.new Chip(options[i], 24, i == now);
            c.setOnClickListener(v -> {
                for (int j = 0; j < chips.size(); j++) chips.get(j).set(j == k);
                pick.at(k);
            });
            chips.add(c);
            r.addView(c, ui.margins(WRAP, WRAP, 0, 0, 14, 0));
        }
        col.addView(r);
    }

    /** Chips in lines as wide as the section. */
    private void wrap(LinearLayout col, List<TvUi.Chip> chips) {
        LinearLayout r = null;
        float used = 0, room = ui.px(1300);
        for (TvUi.Chip c : chips) {
            float w = c.getPaint().measureText(c.getText() + "  1ª") + c.getPaddingLeft() * 2 + ui.px(14);
            if (r == null || used + w > room) {
                r = ui.row();
                used = 0;
                col.addView(r, ui.margins(WRAP, WRAP, 0, 0, 0, 14));
            }
            r.addView(c, ui.margins(WRAP, WRAP, 0, 0, 14, 0));
            used += w;
        }
    }

    // MARK: - Minhas listas

    private final Map<Integer, TextView> states = new HashMap<>();
    private final Map<Integer, TvUi.Chip> updates = new HashMap<>();
    private final Map<Integer, Long> askedAt = new HashMap<>();

    private void lists(LinearLayout col) {
        states.clear();
        updates.clear();
        about(col, "O catálogo se atualiza sozinho todo dia. Atualize agora se o provedor colocou algo novo.");
        for (Iptv.Source src : iptv.sources()) {
            LinearLayout box = ui.column();
            box.setPadding(ui.px(28), ui.px(24), ui.px(28), ui.px(26));
            box.setBackground(TvUi.round(ui.panel, 22 * ui.k));
            box.addView(ui.text(src.name, 28, Ui.semibold, ui.ink));
            TextView line = ui.text("", 23, Ui.medium, ui.dim);
            states.put(src.id, line);
            box.addView(line, ui.margins(MATCH, WRAP, 0, 10, 0, 20));
            LinearLayout r = ui.row();
            TvUi.Chip update = ui.button("↻  Atualizar agora", true, null);
            update.setOnClickListener(v -> {
                if (src.busy() != null) return;
                askedAt.put(src.id, System.currentTimeMillis());
                iptv.refresh(src);
                lines();
            });
            updates.put(src.id, update);
            TvUi.Chip out = ui.button("Remover", false, null);
            // Two OKs: the first only asks (for 5 s).
            out.setOnClickListener(v -> {
                if (out.getTag() == null) {
                    out.setTag("ask");
                    out.setText("OK de novo para remover");
                    out.postDelayed(() -> { out.setTag(null); out.setText("Remover"); }, 5000);
                    return;
                }
                iptv.remove(src);
                a.listAdded();
            });
            r.addView(update, ui.margins(WRAP, WRAP, 0, 0, 14, 0));
            r.addView(out);
            box.addView(r);
            col.addView(box, ui.margins(MATCH, WRAP, 0, 14, 0, 6));
        }
        Iptv.Source gone = iptv.removed();
        if (gone != null) col.addView(ui.button("↺  Restaurar a lista “" + gone.name + "”", false, () -> { iptv.restore(); a.listAdded(); }), ui.margins(WRAP, WRAP, 0, 18, 0, 0));
    }

    private static String n(int v) { return String.format(Ui.locale(), "%,d", v); }

    /** Each list's line and button, as it is now. */
    private void lines() {
        for (Iptv.Source src : iptv.sources()) {
            TextView line = states.get(src.id);
            TvUi.Chip update = updates.get(src.id);
            if (line == null || update == null) continue;
            String busy = src.busy();
            Long asked = askedAt.get(src.id);
            set(line, busy != null ? busy : !src.error.isEmpty() ? src.error
                    : n(src.movies) + " filmes  ·  " + n(src.shows) + " séries  ·  " + n(src.channels) + " canais"
                    + (src.at == 0 ? "" : "\nAtualizada em " + new java.text.SimpleDateFormat("dd/MM 'às' HH:mm", java.util.Locale.US).format(new java.util.Date(src.at)))
                    + (src.expires.isEmpty() ? "" : "  ·  vence em " + src.expires)
                    + (src.maxConnections > 0 ? "  ·  " + src.maxConnections + (src.maxConnections == 1 ? " tela" : " telas") : ""));
            line.setTextColor(busy == null && !src.error.isEmpty() ? 0xFFFF6B5E : ui.dim);
            line.setLineSpacing(ui.px(6), 1);
            set(update, busy != null ? "Atualizando…" : asked != null && src.at >= asked ? "✓  Atualizada" : "↻  Atualizar agora");
        }
    }

    private static void set(TextView t, String s) { if (!s.contentEquals(t.getText())) t.setText(s); }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            lines();
            if (phone != null && !phone.running()) closePhone();   // its 10 minutes went by
            handler.postDelayed(this, 800);
        }
    };

    // MARK: - Adicionar lista

    private PhoneAdd phone;
    private Runnable phoneClosed;

    /** The form on the phone closes when the screen goes. */
    void closePhone() {
        if (phone != null) phone.stop();
        phone = null;
        if (phoneClosed != null) phoneClosed.run();
    }

    private void add(LinearLayout col) {
        about(col, "Use os dados que o seu provedor enviou. Eles ficam salvos só nesta TV.");
        // From the phone: the TV shows an address and a code; the form is typed there, with a real keyboard.
        TextView info = ui.text("", 23, Ui.medium, ui.ink);
        info.setLineSpacing(ui.px(5), 1);
        ImageView qr = new ImageView(a);   // on white with its quiet border, beside the address (for a phone that can't read it)
        qr.setBackground(TvUi.round(0xFFFFFFFF, 20 * ui.k));
        LinearLayout row = ui.row();
        row.addView(qr, ui.margins(ui.px(296), ui.px(296), 0, 0, 36, 0));
        row.addView(info, new LinearLayout.LayoutParams(0, WRAP, 1));
        row.setVisibility(View.GONE);
        TvUi.Chip go = ui.button("📱  Adicionar pelo celular", true, null);
        phoneClosed = () -> { go.setText("📱  Adicionar pelo celular"); row.setVisibility(View.GONE); };
        go.setOnClickListener(v -> {
            if (phone != null && phone.running()) return;
            phone = new PhoneAdd(iptv, new PhoneAdd.Listener() {
                private void say(String button, String text, int color) {
                    go.setText(button);
                    info.setText(text);
                    info.setTextColor(color);
                }
                @Override public void opened() {
                    say("📱  Celular conectado", "O celular abriu a página.\n\nPreencha os dados da lista por lá e toque em “Enviar para a TV”.", ui.ink);
                }
                @Override public void connecting() {
                    say("📱  Conectando…", "Recebi os dados do celular.\n\nConectando à sua lista…", ui.ink);
                }
                @Override public void failed(String why) {
                    say("📱  Não conectou", why + "\n\nCorrija no celular e envie de novo.", 0xFFFF6B5E);
                }
                @Override public void added(String name) {
                    TvUi.notice(a, "✅  Lista conectada! Baixando os canais e filmes…", true);
                    next(true);
                    a.listAdded();
                }
            });
            info.setTextColor(ui.ink);
            String at = phone.start();
            row.setVisibility(View.VISIBLE);
            qr.setVisibility(View.GONE);
            if (at == null) {
                info.setText("A TV não está na rede de casa agora. Confira o Wi-Fi ou use os campos abaixo.");
                phone = null;
                return;
            }
            go.setText("📱  Aberto por 10 minutos");
            boolean[][] code = Qr.encode(phone.link(at));
            if (code != null) {
                int n = Qr.SIZE + 8;   // 4 light modules around it, which cameras need
                android.graphics.Bitmap small = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888);
                for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
                    boolean on = y >= 4 && x >= 4 && y < n - 4 && x < n - 4 && code[y - 4][x - 4];
                    small.setPixel(x, y, on ? 0xFF000000 : 0);
                }
                android.graphics.drawable.BitmapDrawable d = new android.graphics.drawable.BitmapDrawable(a.getResources(), small);
                d.setFilterBitmap(false);   // sharp squares
                qr.setScaleType(ImageView.ScaleType.FIT_XY);
                qr.setImageDrawable(d);
                qr.setVisibility(View.VISIBLE);
            }
            info.setText((code != null ? "Aponte a câmera do celular para o QR code.\nEle precisa estar no mesmo Wi-Fi da TV.\n\nSe não abrir, digite no navegador do celular:\n"
                    : "No celular, no mesmo Wi-Fi da TV, abra:\n") + at + "\n\nCódigo: " + phone.code());
            row.post(() -> row.requestRectangleOnScreen(new android.graphics.Rect(0, 0, row.getWidth(), row.getHeight())));
        });
        col.addView(go, ui.margins(WRAP, WRAP, 0, 12, 0, 0));
        col.addView(row, ui.margins(MATCH, WRAP, 0, 22, 0, 6));
        label(col, "Ou pelo controle");
        about(col, "Cole o link M3U no primeiro campo (o usuário e a senha saem dele), ou preencha os três.");
        EditText server = field("Servidor ou link M3U (ex.: http://exemplo.com:8080)", false), name = field("Nome (opcional)", false),
                user = field("Usuário", false), pass = field("Senha", true);
        // The whole link typed or pasted in the first field fills the user and password on leaving it.
        View.OnFocusChangeListener look = server.getOnFocusChangeListener();
        server.setOnFocusChangeListener((v, f) -> {
            look.onFocusChange(v, f);
            String[] link = f ? null : Iptv.parseLink(server.getText().toString());
            if (link == null) return;
            server.setText(link[0]);
            if (user.getText().toString().trim().isEmpty()) user.setText(link[1]);
            if (pass.getText().toString().trim().isEmpty()) pass.setText(link[2]);
        });
        col.addView(pair(server, 2, name, 1), ui.margins(MATCH, WRAP, 0, 8, 0, 14));
        col.addView(pair(user, 1, pass, 1), ui.margins(MATCH, WRAP, 0, 0, 0, 18));
        TextView state = ui.text("", 20, Ui.medium, 0xFFFF6B5E);
        TvUi.Chip connect = ui.button("Conectar", true, null);
        boolean[] busy = {false};
        connect.setOnClickListener(v -> {
            if (busy[0]) return;   // a second OK while it connects would add the list twice
            busy[0] = true;
            connect.setText("Conectando…");
            state.setText("");
            iptv.add(name.getText().toString(), server.getText().toString(), user.getText().toString(), pass.getText().toString(), err -> {
                busy[0] = false;
                connect.setText("Conectar");
                if (err != null) { state.setText(err); return; }
                next(true);
                a.listAdded();
            });
        });
        col.addView(connect, ui.margins(WRAP, WRAP, 0, 0, 0, 0));
        col.addView(state, ui.margins(ui.px(1100), WRAP, 0, 14, 0, 0));
    }

    private LinearLayout pair(View one, int w1, View two, int w2) {
        LinearLayout r = ui.row();
        r.addView(one, new LinearLayout.LayoutParams(0, ui.px(68), w1));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ui.px(68), w2);
        p.leftMargin = ui.px(14);
        r.addView(two, p);
        return r;
    }

    private EditText field(String hint, boolean password) { return a.field(hint, "", password); }

    // MARK: - Reprodução

    private void play(LinearLayout col) {
        about(col, "O que toca primeiro quando um título ou canal tem mais de uma versão. Dá para trocar em “Fonte” a qualquer hora.");
        choice(col, "Áudio", new String[] {"Dublado", "Legendado"}, iptv.preferDubbed() ? 0 : 1, i -> iptv.setPreferDubbed(i == 0));
        choice(col, "Qualidade", new String[] {"Full HD (mais leve)", "4K"}, iptv.prefer4k() ? 1 : 0, i -> iptv.setPrefer4k(i == 1));
        // Adult channels and categories: hidden until turned on here (every tab, the search and the mosaic leave them out).
        boolean adult = a.getSharedPreferences("iptv", Context.MODE_PRIVATE).getBoolean("adult", false);
        choice(col, "Conteúdo adulto", new String[] {"Esconder", "Mostrar"}, adult ? 1 : 0, i -> Lineup.setAdult(a, i == 1));
    }

    // MARK: - Seu gosto, Streamings, Tela inicial (the full version)

    private static String ranked(String key, List<String> favs) {
        int i = favs.indexOf(key);
        return Movies.genreName(key) + (i >= 0 ? "  " + (i + 1) + "ª" : "");
    }

    private void taste(LinearLayout col) {
        about(col, "As sugestões da tela inicial e do Para você seguem isto.");
        label(col, "O que você mais gosta (OK marca a 1ª, a 2ª e a 3ª preferência)");
        List<String> favs = new ArrayList<>(movies.favourites());
        List<TvUi.Chip> chips = new ArrayList<>();
        for (String[] g : Movies.GENRES) {
            String key = g[0];
            TvUi.Chip c = ui.new Chip(ranked(key, favs), 24, favs.contains(key));
            c.setOnClickListener(v -> {
                if (favs.contains(key)) favs.remove(key);
                else if (favs.size() < 3) favs.add(key);
                else { TvUi.notice(a, "São até três. Desmarque uma para trocar.", false); return; }
                for (int j = 0; j < chips.size(); j++) {
                    chips.get(j).setText(ranked(Movies.GENRES[j][0], favs));
                    chips.get(j).set(favs.contains(Movies.GENRES[j][0]));
                }
                movies.setFavourites(favs);
            });
            chips.add(c);
        }
        wrap(col, chips);
        label(col, "Não quero ver");
        List<String> avoided = new ArrayList<>(movies.avoid());
        List<TvUi.Chip> no = new ArrayList<>();
        for (String key : new String[] {"terror", "romance", "animacao", "documentario", "reality", "infantil", "guerra", "familia"}) {
            TvUi.Chip c = ui.new Chip(Movies.genreName(key), 24, avoided.contains(key));
            c.setOnClickListener(v -> {
                if (avoided.contains(key)) avoided.remove(key); else avoided.add(key);
                c.set(avoided.contains(key));
                movies.setAvoid(avoided);
            });
            no.add(c);
        }
        wrap(col, no);
        choice(col, "Nota mínima nas sugestões", new String[] {"★ 6+", "★ 7+", "★ 8+"}, movies.minRating() - 6, i -> movies.setMinRating(i + 6));
    }

    private void services(LinearLayout col) {
        about(col, "Marque os que você assina: as sugestões mostram o que está neles. Começa com os apps instalados na TV.");
        List<String> mine = new ArrayList<>(movies.subscriptions());
        List<TvUi.Chip> chips = new ArrayList<>();
        for (Object[] s : Movies.SERVICES) {
            String name = (String) s[0];
            TvUi.Chip c = ui.new Chip(name, 24, mine.contains(name));
            c.setOnClickListener(v -> {
                if (mine.contains(name)) mine.remove(name); else mine.add(name);
                c.set(mine.contains(name));
                movies.setSubscriptions(mine);
            });
            chips.add(c);
        }
        LinearLayout box = ui.column();
        wrap(box, chips);
        col.addView(box, ui.margins(MATCH, WRAP, 0, 16, 0, 0));
    }

    private LinearLayout week;
    private TvUi.Chip refresh;

    private void home(LinearLayout col) {
        about(col, "O que a tela inicial mostra esta semana. Muda toda segunda-feira, ou quando você mexe em Seu gosto e Streamings.");
        refresh = ui.button("↻  Atualizar agora", true, null);
        refresh.setOnClickListener(v -> { refresh.setText("Atualizando…"); movies.refreshHome(true); });
        col.addView(refresh, ui.margins(WRAP, WRAP, 0, 12, 0, 16));
        week = ui.column();
        col.addView(week);
        week();
    }

    private void week() {
        if (week == null) return;
        week.removeAllViews();
        Movies.Home home = movies.home;
        if (home == null) { week.addView(ui.text("Montando…", 20, Ui.medium, ui.dim)); return; }
        if (home.hero != null) week.addView(line("★", "Destaque: " + home.hero.name, home.heroLabel.replace("DESTAQUE DA SEMANA · ", "")));
        int i = 1;
        for (Movies.Row row : home.rows) week.addView(line(String.valueOf(i++), row.title, row.items.size() + " títulos"));
    }

    private View line(String n, String title, String sub) {
        LinearLayout r = ui.row();
        r.setPadding(0, ui.px(10), 0, ui.px(10));
        TextView badge = ui.text(n, 18, Ui.semibold, ui.ink);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(TvUi.round(ui.chip, 12 * ui.k));
        r.addView(badge, TvUi.lp(ui.px(42), ui.px(42)));
        r.addView(ui.text(title, 24, Ui.semibold, ui.ink), ui.margins(WRAP, WRAP, 18, 0, 14, 0));
        r.addView(ui.text(sub, 21, Ui.medium, ui.dim));
        return r;
    }

    /** The week's rows came. */
    void onMovies() {
        week();
        if (refresh != null) refresh.setText("↻  Atualizar agora");
    }

    // MARK: - Modo leve

    private void light(LinearLayout col) {
        about(col, (Lite.on() ? "Ligado agora. " : "Desligado agora. ") + "Para aparelhos com pouca memória: só as suas listas, sem as sugestões de filmes e com menos efeitos.");
        String[] modes = {"auto", "on", "off"};
        int now = 0;
        for (int i = 0; i < 3; i++) if (modes[i].equals(Lite.choice(a))) now = i;
        choice(col, "Nesta TV", new String[] {"Automático", "Ligado", "Desligado"}, now, i -> {
            Lite.setChoice(a, modes[i]);
            TvUi.notice(a, "Desligue e ligue o aparelho para valer.", true);
        });
    }
}

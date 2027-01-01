package io.freemytv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * Small building blocks for the movie screens, in the 1920×1080 space scaled to the screen: text, focusable chips and
 * buttons (white when focused, a little bigger), and poster cards with the rating and the streaming service. Day and
 * night palettes follow the home screen.
 */
final class TvUi {
    final Context c;
    final float k;
    final boolean dark;
    final int bg, ink, dim, faint, panel, panelLine, chip, chipOn, chipOnText, strong, focus, focusText;
    /** The dark background of every screen (the home screen's, under the film picture). */
    static final int NIGHT = 0xFF0B0E14;
    static final int ACCENT = 0xFFFFB340, GOOD = 0xFF21D07A;

    TvUi(Context c) {
        this(c, HomeData.get(c).isNight(System.currentTimeMillis()));
    }

    /** dark: the night palette whatever the time (screens on a dark picture: details, player, channels). */
    TvUi(Context c, boolean dark) {
        this.c = c;
        k = c.getResources().getDisplayMetrics().widthPixels / 1920f;
        this.dark = dark;
        bg = dark ? NIGHT : 0xFFE9EBEF;
        ink = dark ? 0xFFF5F5F7 : 0xFF1C1C1E;
        dim = dark ? 0xB3FFFFFF : 0xFF6B6B70;
        faint = dark ? 0x80FFFFFF : 0xFF8E8E93;
        panel = dark ? 0x14FFFFFF : 0x9EFFFFFF;
        panelLine = dark ? 0x1AFFFFFF : 0xCCFFFFFF;
        chip = dark ? 0x1AFFFFFF : 0x0F000000;
        // Three looks that can't be mistaken for each other: what's chosen is amber, a main button is a stronger gray,
        // and only what the remote is on is solid.
        chipOn = dark ? 0x38FFB340 : 0x40FFB340;
        chipOnText = dark ? 0xFFFFC56B : 0xFF7A4A00;
        strong = dark ? 0x40FFFFFF : 0x24000000;
        focus = dark ? 0xFFFFFFFF : 0xFF1C1C1E;
        focusText = dark ? 0xFF111111 : 0xFFFFFFFF;
    }

    int px(float v) { return Math.round(v * k); }

    TextView text(String s, float size, Typeface face, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * k);
        t.setTypeface(face);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    TextView line(String s, float size, Typeface face, int color, int lines) {
        TextView t = text(s, size, face, color);
        t.setMaxLines(lines);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    static GradientDrawable round(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    View panel(View content, float pad) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable d = round(panel, 28 * k);
        d.setStroke(Math.max(1, px(1.5f)), panelLine);
        box.setBackground(d);
        box.setPadding(px(pad), px(pad), px(pad), px(pad));
        box.addView(content);
        return box;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT, MATCH = ViewGroup.LayoutParams.MATCH_PARENT;

    LinearLayout.LayoutParams margins(int w, int h, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = lp(w, h);
        p.setMargins(px(l), px(t), px(r), px(b));
        return p;
    }

    // MARK: - Notices

    /** A short notice at the bottom, drawn like the pill (Android's own gray toast looks like another app's). */
    static void notice(Context c, String text, boolean longer) {
        float k = c.getResources().getDisplayMetrics().widthPixels / 1920f;
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 24 * k);
        t.setTypeface(Ui.semibold);
        t.setTextColor(0xFFF5F5F7);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER);
        t.setMaxWidth(Math.round(1100 * k));
        t.setPadding(Math.round(34 * k), Math.round(22 * k), Math.round(34 * k), Math.round(22 * k));
        GradientDrawable g = round(0xF2262A33, 34 * k);
        g.setStroke(Math.max(1, Math.round(1.5f * k)), 0x33FFFFFF);
        t.setBackground(g);
        android.widget.Toast toast = new android.widget.Toast(c.getApplicationContext());
        toast.setView(t);
        toast.setDuration(longer ? android.widget.Toast.LENGTH_LONG : android.widget.Toast.LENGTH_SHORT);
        toast.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, Math.round(64 * k));
        toast.show();
    }

    // MARK: - Chips and buttons

    /** What the remote is on grows a little; in light mode it only changes color (growing text is slow on a weak GPU). */
    static void grow(View v, boolean on, float by) {
        v.setTranslationZ(on ? 1 : 0);   // above its neighbours while it's bigger
        if (Lite.on()) return;
        v.animate().scaleX(on ? by : 1f).scaleY(on ? by : 1f).setDuration(130).start();
    }

    /** A pill: `on` = chosen (amber), `primary` = a main button. Focused: solid, a bit bigger. */
    final class Chip extends TextView {
        boolean on;
        private final float size;
        /** A tab of the light mode's pill: no fill at rest (the pill is the glass), bold when selected. */
        boolean tab;
        /** A main button: it stands out at rest, without looking chosen. */
        boolean primary;
        private final GradientDrawable fill = new GradientDrawable();

        Chip(String label, float size, boolean on) {
            super(c);
            this.on = on;
            this.size = size;
            setText(label);
            setTextSize(TypedValue.COMPLEX_UNIT_PX, size * k);
            setTypeface(Ui.semibold);
            setGravity(Gravity.CENTER);
            setIncludeFontPadding(false);
            setSingleLine(true);
            setPadding(px(size * 0.85f), 0, px(size * 0.85f), 0);
            setHeight(px(size * 2.3f));
            setFocusable(true);
            setClickable(true);
            setOnFocusChangeListener((v, f) -> paint());
            paint();
        }

        void set(boolean on) {
            this.on = on;
            paint();
        }

        /** Focused, a chip grows a little: the rows and panels it's in must let it show past their edges. */
        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            android.view.ViewParent p = getParent();
            for (int i = 0; i < 4 && p instanceof ViewGroup; i++, p = p.getParent()) {
                if (p instanceof android.widget.ScrollView || p instanceof android.widget.HorizontalScrollView) {
                    // A scrolling area keeps clipping at its own edge: it needs a margin inside for the 6% a focused
                    // chip grows (sideways in a vertical list, above and below in a horizontal row).
                    ViewGroup sv = (ViewGroup) p;
                    sv.setClipToPadding(false);
                    int m = px(12);
                    if (p instanceof android.widget.ScrollView) {
                        if (sv.getPaddingLeft() < m || sv.getPaddingRight() < m)
                            sv.setPadding(Math.max(m, sv.getPaddingLeft()), sv.getPaddingTop(), Math.max(m, sv.getPaddingRight()), sv.getPaddingBottom());
                    } else if (sv.getPaddingTop() < m / 2 || sv.getPaddingBottom() < m / 2) {
                        sv.setPadding(sv.getPaddingLeft(), Math.max(m / 2, sv.getPaddingTop()), sv.getPaddingRight(), Math.max(m / 2, sv.getPaddingBottom()));
                    }
                    break;
                }
                ((ViewGroup) p).setClipChildren(false);
                ((ViewGroup) p).setClipToPadding(false);
            }
        }

        void paint() {
            boolean f = isFocused();
            fill.setCornerRadius(tab ? 999 : size * 0.6f * k);
            fill.setColor(tab ? (f ? 0xFFFFFFFF : on ? (dark ? 0x38FFFFFF : 0x14000000) : 0) : f ? focus : on ? chipOn : primary ? strong : chip);
            if (getBackground() != fill) setBackground(fill);
            if (tab) setTypeface(on ? Ui.semibold : Ui.medium);
            setTextColor(tab ? (f ? 0xFF1D1D1F : on ? ink : dim) : f ? focusText : on ? chipOnText : ink);
            grow(this, f, tab ? 1.05f : 1.06f);
        }
    }

    /** A tab of the pill at the top (light mode): the same size and place as the home screen's. */
    Chip tab(String label, boolean on) {
        Chip t = new Chip(label, 30, on);
        t.setPadding(px(HomeView.NAV_PAD), 0, px(HomeView.NAV_PAD), 0);
        t.setHeight(px(68));
        t.tab = true;
        t.paint();
        return t;
    }

    /** A round button at the top right (the home screen's): glass at rest, white and a little bigger when focused. */
    View roundButton(String symbol, String label, Runnable click) {
        final int size = px(68);
        View v = new View(c) {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas cv) {
                boolean f = isFocused();
                p.setStyle(android.graphics.Paint.Style.FILL);
                float cx = getWidth() / 2f, cy = getHeight() / 2f, r = size / 2f;
                p.setColor(f ? 0xFFFFFFFF : dark ? 0x2EFFFFFF : 0xA6FFFFFF);
                cv.drawCircle(cx, cy, r, p);
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(px(1.5f));
                p.setColor(dark ? 0x1FFFFFFF : 0xE6FFFFFF);
                if (!f) cv.drawCircle(cx, cy, r - px(1), p);
                Symbols.draw(c, cv, symbol, cx, cy, 27 * k, f ? 0xFF1D1D1F : dark ? 0xEBFFFFFF : 0xFF1D1D1F);
            }
        };
        v.setFocusable(true);
        v.setClickable(true);
        v.setContentDescription(label);
        v.setOnClickListener(x -> { if (click != null) click.run(); });
        v.setOnFocusChangeListener((x, f) -> {
            x.invalidate();
            grow(x, f, 1.1f);
        });
        v.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return v;
    }

    /** The glass capsule that holds the pill's tabs. */
    LinearLayout pill() {
        LinearLayout p = new LinearLayout(c);
        p.setOrientation(LinearLayout.HORIZONTAL);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setPadding(px(6), px(6), px(6), px(6));
        GradientDrawable g = round(dark ? 0x2EFFFFFF : 0xA6FFFFFF, px(40));
        g.setStroke(px(1.5f), dark ? 0x1FFFFFFF : 0xE6FFFFFF);
        p.setBackground(g);
        p.setClipChildren(false);
        p.setClipToPadding(false);
        return p;
    }

    Chip chip(String label, boolean on, Runnable click) {
        Chip ch = new Chip(label, 20, on);
        if (click != null) ch.setOnClickListener(v -> click.run());
        return ch;
    }

    Chip button(String label, boolean primary, Runnable click) {
        Chip b = new Chip(label, 23, false);
        b.primary = primary;
        b.paint();
        if (click != null) b.setOnClickListener(v -> click.run());
        return b;
    }

    // MARK: - Posters

    /** A focusable poster with the rating (top left) and, once known, the streaming service (top right). */
    final class Poster extends FrameLayout {
        final Movies.Title t;
        final ImageView image;
        final TextView provider;

        Poster(Movies.Title t, int w, int h, boolean withProvider) {
            super(c);
            this.t = t;
            setLayoutParams(new LinearLayout.LayoutParams(w, h));
            setFocusable(true);
            setClickable(true);
            image = new ImageView(c);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setBackgroundColor(dark ? 0xFF2A2D35 : 0xFFCDD1D8);
            addView(image, new LayoutParams(MATCH, MATCH));
            float r = 18 * k;
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r); }
            });
            setClipToOutline(true);
            Img.into(image, Img.tmdb(t.poster, w > px(220) ? "w500" : "w342"), w);
            TextView rate = new TextView(c);
            rate.setText("★ " + Movies.rating(t.rating));
            rate.setTextSize(TypedValue.COMPLEX_UNIT_PX, 16 * k);
            rate.setTypeface(Ui.semibold);
            rate.setTextColor(Color.WHITE);
            rate.setIncludeFontPadding(false);
            rate.setGravity(Gravity.CENTER);
            rate.setPadding(px(9), 0, px(9), 0);
            rate.setBackground(round(0xC7000000, 8 * k));
            LayoutParams rp = new LayoutParams(WRAP, px(28));
            rp.setMargins(px(10), px(10), 0, 0);
            addView(rate, rp);
            provider = new TextView(c);
            provider.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13 * k);
            provider.setTypeface(Ui.semibold);
            provider.setTextColor(0xFF1C1C1E);
            provider.setIncludeFontPadding(false);
            provider.setGravity(Gravity.CENTER);
            provider.setPadding(px(8), 0, px(8), 0);
            provider.setBackground(round(0xEBFFFFFF, 8 * k));
            provider.setVisibility(GONE);
            LayoutParams pp = new LayoutParams(WRAP, px(28), Gravity.END);
            pp.setMargins(0, px(10), px(10), 0);
            addView(provider, pp);
            if (Iptv.get(c).has(t)) {
                // On your IPTV list: a purple tag at the bottom.
                TextView tag = new TextView(c);
                tag.setText("IPTV");
                tag.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13 * k);
                tag.setTypeface(Ui.semibold);
                tag.setTextColor(Color.WHITE);
                tag.setIncludeFontPadding(false);
                tag.setGravity(Gravity.CENTER);
                tag.setPadding(px(8), 0, px(8), 0);
                tag.setBackground(round(0xFF7C5CFF, 8 * k));
                LayoutParams tp = new LayoutParams(WRAP, px(26), Gravity.BOTTOM | Gravity.START);
                tp.setMargins(px(10), 0, 0, px(10));
                addView(tag, tp);
            }
            GradientDrawable ring = new GradientDrawable();
            ring.setCornerRadius(r);
            ring.setStroke(px(5), 0xFFFFFFFF);
            ring.setColor(0);
            setForeground(null);
            // No shadows: on the TV box's GPU, dozens of them redrawn while scrolling made the posters flicker.
            setOnFocusChangeListener((v, f) -> {
                setForeground(f ? ring : null);
                grow(this, f, 1.08f);
            });
            if (withProvider) loadProvider();
        }

        private void loadProvider() {
            List<Movies.Provider> known = Movies.get(c).cachedProviders(t);
            if (known != null) { showProvider(known); return; }
            Movies.get(c).run(() -> Movies.get(c).providers(t), this::showProvider);
        }

        private void showProvider(List<Movies.Provider> list) {
            if (list == null || list.isEmpty()) return;
            provider.setText(list.get(0).name);
            provider.setVisibility(VISIBLE);
        }
    }

    /** A poster with its title and "2019 · Suspense" under it. */
    LinearLayout card(Movies.Title t, int w, Runnable click) {
        LinearLayout box = column();
        Poster p = new Poster(t, w, Math.round(w * 1.5f), true);
        if (click != null) p.setOnClickListener(v -> click.run());
        box.addView(p);
        TextView name = line(t.name, 19, Ui.semibold, ink, 1);
        box.addView(name, margins(w, WRAP, 0, 12, 0, 0));
        String meta = (t.year.isEmpty() ? t.kindLabel() : t.year) + (Movies.firstGenre(t).isEmpty() ? "" : " · " + Movies.firstGenre(t));
        box.addView(line(meta, 16, Ui.medium, dim, 1), margins(w, WRAP, 0, 4, 0, 0));
        return box;
    }

    static void open(Context c, String kind, int id) {
        c.startActivity(HomeApps.fresh(c, new android.content.Intent(c, MovieActivity.class).putExtra("kind", kind).putExtra("id", id)));
    }

    static void open(Context c, Movies.Title t) {
        c.startActivity(HomeApps.fresh(c, new android.content.Intent(c, MovieActivity.class).putExtra("kind", t.kind).putExtra("id", t.id)));
    }
}

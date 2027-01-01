package io.freemytv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;

/** What the grids of Assistir show: posters, the categories on the left and the live channels. */
final class Cells {
    private Cells() {}

    /** From a text's center line down to its baseline (the font's capitals are 0.727 of its size; measuring it on every frame is slow). */
    private static float mid(Paint p) { return p.getTextSize() * 0.364f; }

    /** Posters with a name and a line under it: your lists' films and shows, Descobrir's titles. */
    abstract static class Posters implements Grid.Cells {
        /** The height of an item as wide as `w`: the picture (2:3), then the two lines. */
        static float tall(float w) { return w * 1.5f + 66; }

        private final TvUi ui;
        private final Grid.Cut cut = new Grid.Cut();
        private final Grid.Pictures pictures = new Grid.Pictures();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private TextPaint name, sub, tag, blank;
        private final boolean still = Lite.on();
        Grid grid;

        Posters(TvUi ui) { this.ui = ui; }

        abstract String image(int i);
        /** The line under the name ("Dublado · Casa"). */
        abstract String meta(int i);
        /** On the picture, top left ("4K", "★ 7.8"), or "". */
        abstract String badge(int i);
        /** Bottom left, in purple ("IPTV"), or "". */
        String mark(int i) { return ""; }
        /** How much of it was watched, 0 to 1 (0: no bar). */
        float seen(int i) { return 0; }

        void changed() { cut.clear(); }

        @Override public void draw(Canvas c, int i, float w, float full, float f) {
            float k = ui.k, h = w * 1.5f, rad = 16 * k;
            if (name == null) {
                name = grid.paint(21, Ui.semibold, ui.ink);
                sub = grid.paint(18, Ui.medium, ui.dim);
                tag = grid.paint(16, Ui.semibold, 0xFFFFFFFF);
                blank = grid.paint(20, Ui.semibold, ui.dim);
            }
            // Names take work to clean: made once for each item, then kept with the cut text.
            String title = cut.had(i, 0);
            if (title == null) title = cut.get(i, 0, name(i), name, w);
            String meta = cut.had(i, 1);
            if (meta == null) meta = cut.get(i, 1, meta(i), sub, w);
            name.setAlpha(still || f > 0.5f ? 255 : 225);
            // The selected picture grows; its name steps aside.
            float down = (still ? 4 * k : h * 0.02f + 6 * k) * f;
            c.drawText(title, 0, h + 30 * k + down, name);
            c.drawText(meta, 0, h + 55 * k + down, sub);
            if (!still && f > 0) c.scale(1 + 0.04f * f, 1 + 0.04f * f, w / 2, h / 2);
            String url = image(i);
            Bitmap b = grid.running() ? Img.ready(url) : Img.get(url, Math.round(w));
            if (b != null) {
                pictures.cover(c, b, w, h, rad);
            } else {
                p.setStyle(Paint.Style.FILL);
                p.setColor(ui.dark ? 0xFF1D2129 : 0xFFD5D9E0);
                r.set(0, 0, w, h);
                c.drawRoundRect(r, rad, rad, p);
                String t = cut.had(i, 2);
                if (t == null) t = cut.get(i, 2, name(i), blank, w - 28 * k);
                c.drawText(t, (w - blank.measureText(t)) / 2, h / 2, blank);
            }
            String badge = badge(i);
            if (!badge.isEmpty()) {
                float bw = tag.measureText(badge) + 16 * k;
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xC7000000);
                r.set(9 * k, 9 * k, 9 * k + bw, 36 * k);
                c.drawRoundRect(r, 7 * k, 7 * k, p);
                c.drawText(badge, 17 * k, 22.5f * k + mid(tag), tag);
            }
            String mark = mark(i);
            if (!mark.isEmpty()) {
                float bw = tag.measureText(mark) + 16 * k;
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF7C5CFF);
                r.set(9 * k, h - 36 * k, 9 * k + bw, h - 9 * k);
                c.drawRoundRect(r, 7 * k, 7 * k, p);
                c.drawText(mark, 17 * k, h - 22.5f * k + mid(tag), tag);
            }
            float seen = seen(i);
            if (seen > 0) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x99000000);
                r.set(12 * k, h - 20 * k, w - 12 * k, h - 13 * k);
                c.drawRoundRect(r, 4 * k, 4 * k, p);
                p.setColor(TvUi.ACCENT);
                r.right = r.left + Math.max(7 * k, r.width() * Math.min(1, seen));
                c.drawRoundRect(r, 4 * k, 4 * k, p);
            }
            if (f > 0.02f) {
                // A gap, then the ring: it reads on any picture, light or dark.
                float o = 6 * k;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(4 * k);
                p.setColor(Ui.alpha(ui.dark ? 0xFFFFFFFF : 0xFF111111, f));
                r.set(-o, -o, w + o, h + o);
                c.drawRoundRect(r, rad + o, rad + o, p);
            }
        }
    }

    /** One column of names on the left: what's picked stays marked while the selection is elsewhere. */
    abstract static class Names implements Grid.Cells {
        private final TvUi ui;
        private final Grid.Cut cut = new Grid.Cut();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private TextPaint text, count;
        int picked = -1;
        Grid grid;

        Names(TvUi ui) { this.ui = ui; }

        String note(int i) { return ""; }
        void changed() { cut.clear(); }

        @Override public void draw(Canvas c, int i, float w, float h, float f) {
            float k = ui.k, rad = 14 * k;
            if (text == null) {
                text = grid.paint(24, Ui.semibold, ui.ink);
                count = grid.paint(20, Ui.medium, ui.dim);
            }
            boolean on = i == picked;
            r.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            if (on && f < 1) {
                p.setColor(ui.chipOn);
                c.drawRoundRect(r, rad, rad, p);
            }
            if (f > 0) {
                p.setColor(Ui.alpha(ui.focus, f));
                c.drawRoundRect(r, rad, rad, p);
            }
            boolean lit = f > 0.5f;
            String note = note(i);
            float nw = note.isEmpty() ? 0 : count.measureText(note) + 14 * k;
            String s = cut.had(i, 0);
            if (s == null) s = cut.get(i, 0, name(i), text, w - 40 * k - nw);
            text.setColor(lit ? ui.focusText : on ? ui.chipOnText : ui.ink);
            c.drawText(s, 20 * k, h / 2 + mid(text), text);
            if (nw > 0) {
                count.setColor(lit ? Ui.alpha(ui.focusText, 0.6f) : ui.dim);
                c.drawText(note, w - 20 * k - nw + 14 * k, h / 2 + mid(count), count);
            }
        }
    }

    /** The live channels: logo, name, the lists it's in, a star on the favourites. */
    abstract static class Channels implements Grid.Cells {
        private final TvUi ui;
        private final Grid.Cut cut = new Grid.Cut();
        private final Grid.Pictures pictures = new Grid.Pictures();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private TextPaint name, meta, star;
        Grid grid;

        Channels(TvUi ui) { this.ui = ui; }

        abstract Lineup.Channel channel(int i);
        abstract boolean favourite(Lineup.Channel ch);
        /** What the speed test found ("1.2s", "✗"), or null. */
        abstract String tested(Lineup.Channel ch);

        void changed() { cut.clear(); }

        @Override public String name(int i) { return channel(i).name; }

        @Override public void draw(Canvas c, int i, float w, float h, float f) {
            float k = ui.k, rad = 18 * k;
            if (name == null) {
                name = grid.paint(23, Ui.semibold, ui.ink);
                meta = grid.paint(18, Ui.medium, ui.dim);
                star = grid.paint(22, Ui.semibold, TvUi.ACCENT);
            }
            Lineup.Channel ch = channel(i);
            int state = ch.state(System.currentTimeMillis());
            boolean lit = f > 0.5f;
            float a = state == Lineup.ENDED && !lit ? 0.5f : 1;
            r.set(0, 0, w, h);
            p.setColor(Ui.alpha(ui.chip, a));
            c.drawRoundRect(r, rad, rad, p);
            if (f > 0) {
                p.setColor(Ui.alpha(ui.focus, f));
                c.drawRoundRect(r, rad, rad, p);
            }
            r.set(14 * k, h / 2 - 30 * k, 110 * k, h / 2 + 30 * k);
            p.setColor(lit ? 0x14000000 : ui.dark ? 0x1AFFFFFF : 0xFFFFFFFF);
            c.drawRoundRect(r, 12 * k, 12 * k, p);
            Bitmap b = grid.running() ? Img.ready(ch.icon) : Img.get(ch.icon, Math.round(96 * k));
            if (b != null) pictures.fit(c, b, 20 * k, h / 2 - 24 * k, 104 * k, h / 2 + 24 * k);
            String t = tested(ch);
            String end = t != null ? t : favourite(ch) ? "★" : "";
            float x = 124 * k, room = w - x - 50 * k;
            String s = cut.had(i, 0);
            if (s == null) s = cut.get(i, 0, ch.name, name, room);
            name.setColor(Ui.alpha(lit ? ui.focusText : ui.ink, a));
            c.drawText(s, x, h / 2 - 5 * k, name);
            s = cut.had(i, 1);
            if (s == null) s = cut.get(i, 1, ch.meta(), meta, room);
            meta.setColor(Ui.alpha(state == Lineup.LIVE ? 0xFFE5252A : lit ? 0xFF55555A : ui.dim, a));
            c.drawText(s, x, h / 2 + 24 * k, meta);
            if (!end.isEmpty()) {
                star.setColor(t == null ? (lit ? 0xFFB36B00 : TvUi.ACCENT) : t.startsWith("✗") ? 0xFFFF6B6B : t.equals("…") ? ui.dim : 0xFF21A366);
                star.setTextSize((t == null ? 22 : 17) * k);
                c.drawText(end, w - 16 * k - star.measureText(end), h / 2 + mid(star), star);
            }
        }
    }
}

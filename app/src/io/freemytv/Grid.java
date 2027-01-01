package io.freemytv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A long list or a grid of posters, drawn on one canvas: only what's on screen is drawn, whatever the length, and the
 * selection is a number that only the remote's arrows change. (One view per poster took half a second to build on a
 * 1 GB box, and a "Mostrar mais" button that went away took the focus with it.) It can have titles between its rows.
 */
final class Grid extends View implements Img.Listener {
    /** What's in it and how an item looks. */
    interface Cells {
        /** Draws item i in a w × h box at 0,0. `f`: how selected it is, 0 to 1 (1 only while the grid has the focus). */
        void draw(Canvas c, int i, float w, float h, float f);
        /** OK. */
        void open(int i);
        /** Held OK: true if it did something. */
        default boolean hold(int i) { return false; }
        /** The arrows stopped here. */
        default void focused(int i) {}
        /** What a screen reader says. */
        String name(int i);
    }

    /** A line of items, or a title. */
    private static final class Row { int first, n; String title, note; float top, h; }

    private final Cells cells;
    private final TvUi ui;
    private final int columns;
    private final float itemW, itemH, gapX, gapY;
    private float padX, padTop, padBottom;
    private final List<Row> rows = new ArrayList<>();
    private int count, at, was = -1;
    private long movedAt;
    private float y, target, bottom;
    private long lastDraw;
    private final boolean still = Lite.on();   // light mode: the selection jumps, nothing grows
    private final TextPaint title, note;   // of the sections
    /** Where ◀ on the first column, ▶ on the last and ▲ on the first line lead (null: the arrows look for what's beside). */
    Runnable left, right, up;

    Grid(TvUi ui, int columns, float w, float h, float gapX, float gapY, Cells cells) {
        super(ui.c);
        this.ui = ui;
        this.cells = cells;
        this.columns = columns;
        itemW = w * ui.k;
        itemH = h * ui.k;
        this.gapX = gapX * ui.k;
        this.gapY = gapY * ui.k;
        title = paint(24, Ui.semibold, ui.ink);
        note = paint(18, Ui.medium, ui.dim);
        setFocusable(true);
        setDefaultFocusHighlightEnabled(false);
    }

    TextPaint paint(float size, android.graphics.Typeface face, int color) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTextSize(size * ui.k);
        p.setTypeface(face);
        p.setColor(color);
        return p;
    }

    /** Room around the items (1920-wide pixels), where the selected one grows. */
    Grid pad(float x, float top, float bottom) {
        padX = x * ui.k;
        padTop = top * ui.k;
        padBottom = bottom * ui.k;
        return this;
    }

    // MARK: - What's in it

    /** Starts over with `n` items, from the top. */
    void items(int n) {
        clear();
        section(null, null, n);
        ready(0);
    }

    void clear() {
        rows.clear();
        count = 0;
        bottom = padTop;
    }

    /** Adds n items under a title (null: none). Call ready() after the last one. */
    void section(String t, String extra, int n) {
        if (t != null) {
            Row r = new Row();
            r.title = t;
            r.note = extra;
            r.h = 58 * ui.k;
            r.top = bottom + (rows.isEmpty() ? 0 : 10 * ui.k);
            bottom = r.top + r.h;
            rows.add(r);
        }
        for (int i = 0; i < n; i += columns) {
            Row r = new Row();
            r.first = count + i;
            r.n = Math.min(columns, n - i);
            r.top = bottom;
            r.h = itemH + gapY;
            bottom += r.h;
            rows.add(r);
        }
        count += n;
    }

    /** The items are in: selects one, without an animation. */
    void ready(int select) {
        at = Math.max(0, Math.min(select, count - 1));
        was = -1;
        movedAt = 0;
        y = target = wanted();
        setFocusable(count > 0);
        say();
        invalidate();
    }

    int at() { return at; }
    int count() { return count; }

    /** Moves the selection (from the code, not the arrows). */
    void select(int i) { if (i != at && i >= 0 && i < count) move(i); }

    private void say() { setContentDescription(count == 0 ? null : cells.name(at)); }

    private int rowOf(int i) {
        int lo = 0, hi = rows.size() - 1;
        while (lo < hi) {   // titles have no items: they take the first of the next row
            int mid = (lo + hi) / 2;
            Row r = rows.get(mid);
            int end = r.title != null ? next(mid) : r.first + r.n;
            if (i < end) hi = mid; else lo = mid + 1;
        }
        while (lo < rows.size() - 1 && rows.get(lo).title != null) lo++;
        return lo;
    }

    /** The first item after a title. */
    private int next(int row) {
        for (int i = row + 1; i < rows.size(); i++) if (rows.get(i).title == null) return rows.get(i).first;
        return count;
    }

    // MARK: - The arrows

    /** Where the arrow leads from item i (-1: out of the grid). */
    int step(int i, int key) {
        int row = rowOf(i);
        Row r = rows.get(row);
        int col = i - r.first;
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_LEFT: return col > 0 ? i - 1 : -1;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return col < r.n - 1 ? i + 1 : -1;
            case KeyEvent.KEYCODE_DPAD_UP:
                for (int k = row - 1; k >= 0; k--) if (rows.get(k).title == null) return rows.get(k).first + Math.min(col, rows.get(k).n - 1);
                return -1;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                for (int k = row + 1; k < rows.size(); k++) if (rows.get(k).title == null) return rows.get(k).first + Math.min(col, rows.get(k).n - 1);
                return -1;
            case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_CHANNEL_UP: return Math.max(0, i - columns * page());
            case KeyEvent.KEYCODE_PAGE_DOWN: case KeyEvent.KEYCODE_CHANNEL_DOWN: return Math.min(count - 1, i + columns * page());
            default: return -1;
        }
    }

    private int page() { return Math.max(1, (int) (getHeight() / (itemH + gapY))); }

    @Override public boolean onKeyDown(int key, KeyEvent e) {
        if (count == 0) return super.onKeyDown(key, e);
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (e.getRepeatCount() == 0) e.startTracking();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_PAGE_DOWN: case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_CHANNEL_DOWN:
                int to = step(at, key);
                if (to >= 0) {
                    if (to != at) move(to);
                    return true;
                }
                // Held down to an edge, it stops there: leaving takes a new press.
                if (e.getRepeatCount() > 0) return true;
                if (key == KeyEvent.KEYCODE_DPAD_LEFT && left != null) { left.run(); return true; }
                if (key == KeyEvent.KEYCODE_DPAD_RIGHT && right != null) { right.run(); return true; }
                if (key == KeyEvent.KEYCODE_DPAD_UP && up != null) { up.run(); return true; }
                return key == KeyEvent.KEYCODE_DPAD_DOWN || key == KeyEvent.KEYCODE_DPAD_RIGHT;   // nothing there: stay
            default:
                return super.onKeyDown(key, e);
        }
    }

    @Override public boolean onKeyLongPress(int key, KeyEvent e) { return count > 0 && cells.hold(at); }

    @Override public boolean onKeyUp(int key, KeyEvent e) {
        if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (e.isTracking() && !e.isCanceled() && count > 0) cells.open(at);
            return true;
        }
        return super.onKeyUp(key, e);
    }

    private void move(int to) {
        was = at;
        at = to;
        movedAt = SystemClock.uptimeMillis();
        target = wanted();
        say();
        cells.focused(at);
        invalidate();
    }

    /** The scroll that keeps the selected row in sight, with what comes next showing. */
    private float wanted() {
        if (count == 0 || getHeight() == 0) return 0;
        int i = rowOf(at);
        Row r = rows.get(i);
        float h = getHeight(), top = r.top, end = r.top + itemH;
        if (i > 0 && rows.get(i - 1).title != null) top = rows.get(i - 1).top;
        float margin = Math.min(r.h, Math.max(0, (h - itemH) / 2 - gapY));
        float to = target;
        if (top - margin < to) to = top - margin;
        if (end + margin > to + h) to = end + margin - h;
        return Math.max(0, Math.min(to, Math.max(0, bottom - gapY + padBottom - h)));
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        y = target = wanted();
    }

    // MARK: - Focus

    /** The arrows leave from the selected item, not from the whole grid. */
    @Override public void getFocusedRect(Rect r) {
        if (count == 0) { super.getFocusedRect(r); return; }
        Row row = rows.get(rowOf(at));
        int x = Math.round(padX + (at - row.first) * (itemW + gapX)), top = Math.round(row.top - y);
        r.set(x, top, x + Math.round(itemW), top + Math.round(itemH));
    }

    @Override protected void onFocusChanged(boolean gain, int direction, Rect from) {
        super.onFocusChanged(gain, direction, from);
        was = -1;
        movedAt = SystemClock.uptimeMillis();
        if (gain && count > 0) cells.focused(at);
        invalidate();
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); Img.addListener(this); }
    @Override protected void onDetachedFromWindow() { Img.removeListener(this); super.onDetachedFromWindow(); }
    @Override public void onImage() { invalidate(); }

    // MARK: - Drawing

    @Override protected void onDraw(Canvas c) {
        if (count == 0) return;
        long now = SystemClock.uptimeMillis();
        boolean again = false;
        if (y != target) {
            float dt = Math.min(0.05f, lastDraw == 0 ? 0.016f : (now - lastDraw) / 1000f);
            float d = target - y;
            // Held down, the target runs ahead: never more than a screen behind.
            if (Math.abs(d) > getHeight()) y = target - Math.signum(d) * getHeight();
            y += (target - y) * (1 - (float) Math.exp(-dt * (still ? 24 : 15)));
            if (Math.abs(target - y) < 0.6f) y = target; else again = true;
        }
        float grow = still ? 1 : Math.min(1, (now - movedAt) / 130f);
        if (grow < 1) again = true;
        grow = 1 - (1 - grow) * (1 - grow);
        lastDraw = again ? now : 0;
        boolean on = isFocused();
        float h = getHeight(), off = Math.round(y);
        int save = c.save();
        c.clipRect(-padX, 0, getWidth() + padX, h);
        int first = firstRow(off);
        for (int i = first; i < rows.size(); i++) {
            Row r = rows.get(i);
            float top = r.top - off;
            if (top > h) break;
            if (r.title != null) {
                float base = top + 34 * ui.k;
                c.drawText(r.title, padX + 4 * ui.k, base, title);
                if (r.note != null) c.drawText(r.note, padX + 16 * ui.k + title.measureText(r.title), base, note);
                continue;
            }
            for (int j = 0; j < r.n; j++) {
                int n = r.first + j;
                if (n == at) continue;
                item(c, n, padX + j * (itemW + gapX), top, n == was && on ? 1 - grow : 0);
            }
        }
        Row r = rows.get(rowOf(at));   // last: it grows over its neighbours
        if (r.top - off < h && r.top + r.h > off) item(c, at, padX + (at - r.first) * (itemW + gapX), r.top - off, on ? grow : 0);
        c.restoreToCount(save);
        if (again) postInvalidateOnAnimation();
    }

    private void item(Canvas c, int i, float x, float top, float f) {
        int s = c.save();
        c.translate(x, top);
        cells.draw(c, i, itemW, itemH, f);
        c.restoreToCount(s);
    }

    private int firstRow(float off) {
        int lo = 0, hi = rows.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi) / 2;
            if (rows.get(mid).top + rows.get(mid).h < off) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    /** Going too fast for pictures to be worth loading. */
    boolean running() { return Math.abs(target - y) > getHeight() * 0.8f; }

    // MARK: - Pieces the items share

    /** Texts cut to the width they have, kept while they're around. */
    static final class Cut {
        private final Map<Long, String> made = new LinkedHashMap<Long, String>(128, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Long, String> e) { return size() > 400; }
        };

        /** `slot`: which of the item's texts. */
        String get(int i, int slot, String s, TextPaint p, float w) {
            long key = (long) i << 8 | slot;
            String had = made.get(key);
            if (had != null) return had;
            String cut = s == null || s.isEmpty() ? "" : TextUtils.ellipsize(s, p, w, TextUtils.TruncateAt.END).toString();
            made.put(key, cut);
            return cut;
        }

        String had(int i, int slot) { return made.get((long) i << 8 | slot); }
        void clear() { made.clear(); }
    }

    /** Pictures with round corners, drawn with a shader (clipping each one is slow on old GPUs). */
    static final class Pictures {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Matrix m = new Matrix();
        private final RectF box = new RectF();
        private final Map<Bitmap, BitmapShader> shaders = new LinkedHashMap<Bitmap, BitmapShader>(64, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Bitmap, BitmapShader> e) { return size() > 48; }
        };

        /** Fills the w × h box, cut at the sides or the top and bottom as needed. */
        void cover(Canvas c, Bitmap b, float w, float h, float r) {
            BitmapShader s = shaders.get(b);
            if (s == null) shaders.put(b, s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            float k = Math.max(w / b.getWidth(), h / b.getHeight());
            m.setScale(k, k);
            m.postTranslate((w - b.getWidth() * k) / 2, (h - b.getHeight() * k) / 2);
            s.setLocalMatrix(m);
            p.setShader(s);
            box.set(0, 0, w, h);
            c.drawRoundRect(box, r, r, p);
        }

        /** Whole, inside the box. */
        void fit(Canvas c, Bitmap b, float l, float t, float r, float bt) {
            float k = Math.min((r - l) / b.getWidth(), (bt - t) / b.getHeight()), w = b.getWidth() * k, h = b.getHeight() * k;
            box.set((l + r - w) / 2, (t + bt - h) / 2, (l + r + w) / 2, (t + bt + h) / 2);
            p.setShader(null);
            c.drawBitmap(b, null, box, p);
        }
    }
}

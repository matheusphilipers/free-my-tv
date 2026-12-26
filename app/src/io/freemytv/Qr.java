package io.freemytv;

import java.nio.charset.StandardCharsets;

/**
 * A QR code for a short address (up to 42 bytes): always version 3 (29 x 29), error correction M. That's all "Adicionar
 * pelo celular" needs, so no library comes in for it.
 */
final class Qr {
    static final int SIZE = 29;
    private static final int DATA = 44, EC = 26;

    private Qr() {}

    /** The modules, [row][column], true = dark; null when the text is too long. */
    static boolean[][] encode(String text) {
        byte[] in = text.getBytes(StandardCharsets.UTF_8);
        if (in.length > DATA - 2) return null;
        // Mode (4 bits: bytes), length (8 bits), the bytes, 4 zero bits, then the standard's padding.
        int[] words = new int[DATA + EC];
        words[0] = 0x40 | in.length >> 4;
        words[1] = (in.length & 15) << 4;
        for (int i = 0; i < in.length; i++) {
            int b = in[i] & 255;
            words[i + 1] |= b >> 4;
            words[i + 2] = (b & 15) << 4;
        }
        for (int i = in.length + 2, pad = 0xEC; i < DATA; i++, pad ^= 0xEC ^ 0x11) words[i] = pad;
        errorCorrection(words);

        boolean[][] best = null;
        int bestScore = Integer.MAX_VALUE;
        for (int mask = 0; mask < 8; mask++) {
            boolean[][] m = draw(words, mask);
            int score = penalty(m);
            if (score < bestScore) { bestScore = score; best = m; }
        }
        return best;
    }

    /** Reed-Solomon over GF(256), polynomial 0x11D: fills the last EC words. */
    private static void errorCorrection(int[] words) {
        int[] gen = new int[EC];
        gen[EC - 1] = 1;
        for (int i = 0, root = 1; i < EC; i++, root = times(root, 2)) {
            for (int j = 0; j < EC; j++) {
                gen[j] = times(gen[j], root);
                if (j + 1 < EC) gen[j] ^= gen[j + 1];
            }
        }
        int[] rem = new int[EC];
        for (int i = 0; i < DATA; i++) {
            int f = words[i] ^ rem[0];
            System.arraycopy(rem, 1, rem, 0, EC - 1);
            rem[EC - 1] = 0;
            for (int j = 0; j < EC; j++) rem[j] ^= times(gen[j], f);
        }
        System.arraycopy(rem, 0, words, DATA, EC);
    }

    private static int times(int a, int b) {
        int r = 0;
        for (int i = 7; i >= 0; i--) {
            r = r << 1 ^ (r >> 7) * 0x11D;
            r ^= (b >> i & 1) * a;
        }
        return r;
    }

    private static boolean[][] draw(int[] words, int mask) {
        boolean[][] m = new boolean[SIZE][SIZE], fixed = new boolean[SIZE][SIZE];
        for (int i = 0; i < SIZE; i++) {
            m[6][i] = m[i][6] = i % 2 == 0;   // timing lines
            fixed[6][i] = fixed[i][6] = true;
        }
        int[][] corners = {{3, 3}, {3, SIZE - 4}, {SIZE - 4, 3}};
        for (int[] c : corners) square(m, fixed, c[0], c[1], 4);
        square(m, fixed, 22, 22, 2);   // version 3's alignment square
        // Format: error correction M (00) and the mask, with its own check bits, twice; and the always dark module.
        int rem = mask;
        for (int i = 0; i < 10; i++) rem = rem << 1 ^ (rem >> 9) * 0x537;
        int bits = (mask << 10 | rem) ^ 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean on = (bits >> i & 1) != 0;
            int r = i < 6 ? i : i < 8 ? i + 1 : 8, c = i < 8 ? 8 : i == 8 ? 7 : 14 - i;
            set(m, fixed, r, c, on);
            if (i < 8) set(m, fixed, 8, SIZE - 1 - i, on);
            else set(m, fixed, SIZE - 15 + i, 8, on);
        }
        set(m, fixed, SIZE - 8, 8, true);
        // The words, in two-module columns from the right, up and down.
        int bit = 0;
        for (int right = SIZE - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int v = 0; v < SIZE; v++) {
                for (int j = 0; j < 2; j++) {
                    int c = right - j, r = (right + 1 & 2) == 0 ? SIZE - 1 - v : v;
                    if (fixed[r][c]) continue;
                    boolean on = bit < words.length * 8 && (words[bit >> 3] >> (7 - (bit & 7)) & 1) != 0;
                    bit++;
                    m[r][c] = on ^ masked(mask, r, c);
                }
            }
        }
        return m;
    }

    private static void set(boolean[][] m, boolean[][] fixed, int r, int c, boolean on) {
        m[r][c] = on;
        fixed[r][c] = true;
    }

    /** A finder (reach 4: with its white border) or alignment (reach 2) square around a center. */
    private static void square(boolean[][] m, boolean[][] fixed, int r, int c, int reach) {
        for (int y = -reach; y <= reach; y++) {
            for (int x = -reach; x <= reach; x++) {
                int rr = r + y, cc = c + x, d = Math.max(Math.abs(x), Math.abs(y));
                if (rr < 0 || cc < 0 || rr >= SIZE || cc >= SIZE) continue;
                set(m, fixed, rr, cc, reach == 4 ? d != 2 && d != 4 : d != 1);
            }
        }
    }

    private static boolean masked(int mask, int r, int c) {
        switch (mask) {
            case 0: return (r + c) % 2 == 0;
            case 1: return r % 2 == 0;
            case 2: return c % 3 == 0;
            case 3: return (r + c) % 3 == 0;
            case 4: return (r / 2 + c / 3) % 2 == 0;
            case 5: return r * c % 2 + r * c % 3 == 0;
            case 6: return (r * c % 2 + r * c % 3) % 2 == 0;
            default: return ((r + c) % 2 + r * c % 3) % 2 == 0;
        }
    }

    /** The lower, the easier for a camera: long runs, 2 x 2 blocks and an uneven share of dark count against it. */
    private static int penalty(boolean[][] m) {
        int score = 0, dark = 0;
        for (int a = 0; a < SIZE; a++) {
            int row = 0, col = 0;
            for (int b = 0; b < SIZE; b++) {
                if (m[a][b]) dark++;
                row = b > 0 && m[a][b] == m[a][b - 1] ? row + 1 : 1;
                col = b > 0 && m[b][a] == m[b - 1][a] ? col + 1 : 1;
                score += (row == 5 ? 3 : row > 5 ? 1 : 0) + (col == 5 ? 3 : col > 5 ? 1 : 0);
                if (a > 0 && b > 0 && m[a][b] == m[a - 1][b] && m[a][b] == m[a][b - 1] && m[a][b] == m[a - 1][b - 1]) score += 3;
            }
        }
        return score + Math.abs(dark * 20 - SIZE * SIZE * 10) / (SIZE * SIZE) * 10;
    }
}

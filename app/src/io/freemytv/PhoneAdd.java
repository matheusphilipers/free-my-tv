package io.freemytv;

import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Adding an IPTV list from the phone: typing a server, user and password with the remote is the hard part, so while
 * the Preferences panel shows it, the TV serves a small form on the home network (http://<TV>:8686). The phone sends
 * it with the 4-digit code shown on the TV. Only addresses on the local network are answered, five wrong codes close
 * it, and it stops after 10 minutes, after a list is added, or when the panel goes.
 */
final class PhoneAdd {
    /** What happens on the phone, told on the TV (on the main thread). */
    interface Listener {
        void opened();
        void connecting();
        void failed(String why);
        void added(String name);
    }

    private static final int PORT = 8686;
    private static final long OPEN_FOR = 10 * 60_000;
    private static final int MAX_REQUEST = 16 * 1024;

    private final Iptv iptv;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final String code;
    private volatile ServerSocket socket;
    private final java.util.concurrent.atomic.AtomicInteger wrong = new java.util.concurrent.atomic.AtomicInteger();
    private final Runnable expire = this::stop;

    PhoneAdd(Iptv iptv, Listener listener) {
        this.iptv = iptv;
        this.listener = listener;
        code = String.valueOf(1000 + new SecureRandom().nextInt(9000));
    }

    String code() { return code; }

    /** What the QR code opens: the form with the code already in it. */
    String link(String address) { return address + "/?c=" + code; }

    /** The address to open on the phone, or null if the TV has no address on the local network. */
    String start() {
        String ip = localAddress();
        if (ip == null) return null;
        try {
            ServerSocket s = new ServerSocket();
            s.setReuseAddress(true);
            try {
                s.bind(new java.net.InetSocketAddress(PORT));
            } catch (IOException busy) {
                s.bind(new java.net.InetSocketAddress(0));
            }
            socket = s;
            Thread t = new Thread(this::serve, "phone-add");
            t.setDaemon(true);
            t.start();
            main.postDelayed(expire, OPEN_FOR);
            AppLog.w("iptv: phone form open on port " + s.getLocalPort());
            return "http://" + ip + (s.getLocalPort() == 80 ? "" : ":" + s.getLocalPort());
        } catch (IOException e) {
            return null;
        }
    }

    void stop() {
        main.removeCallbacks(expire);
        ServerSocket s = socket;
        socket = null;
        if (s != null) try { s.close(); } catch (IOException ignored) {}
    }

    boolean running() { return socket != null; }

    /** One thread for each connection: a phone's browser opens a second, idle one in advance, and it mustn't hold the page. */
    private final java.util.concurrent.ExecutorService phones = new java.util.concurrent.ThreadPoolExecutor(
            0, 8, 20, TimeUnit.SECONDS, new java.util.concurrent.SynchronousQueue<>(), r -> {
                Thread t = new Thread(r, "phone-add-page");
                t.setDaemon(true);
                return t;
            });

    private void serve() {
        ServerSocket s;
        while ((s = socket) != null) {
            Socket c = null;
            try {
                c = s.accept();
                Socket phone = c;
                phones.execute(() -> answer(phone));
            } catch (IOException e) {
                if (socket == null) return;
            } catch (java.util.concurrent.RejectedExecutionException busy) {
                try { c.close(); } catch (IOException ignored) {}
            }
        }
    }

    private void answer(Socket phone) {
        try (Socket c = phone) {
            c.setSoTimeout(15000);
            InetAddress from = c.getInetAddress();
            if (from.isSiteLocalAddress() || from.isLoopbackAddress() || from.isLinkLocalAddress()) handle(c);
        } catch (IOException ignored) {
        } catch (RuntimeException e) {
            AppLog.w("iptv: phone form error " + e);
        }
    }

    private void handle(Socket c) throws IOException {
        InputStream in = c.getInputStream();
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) >= 0) {   // up to the blank line after the headers
            head.write(b);
            if (head.size() > MAX_REQUEST) return;
            if (b != '\n') continue;
            String sofar = head.toString("ISO-8859-1");
            if (sofar.endsWith("\r\n\r\n") || sofar.endsWith("\n\n")) break;
        }
        String request = head.toString("ISO-8859-1");
        String first = request.split("\r?\n", 2)[0];
        int length = 0;
        for (String line : request.split("\r?\n")) {
            if (line.toLowerCase(java.util.Locale.ROOT).startsWith("content-length:")) {
                try { length = Integer.parseInt(line.substring(15).trim()); } catch (NumberFormatException ignored) {}
            }
        }
        if (first.startsWith("POST /add")) {
            if (length <= 0 || length > MAX_REQUEST) { reply(c, 413, page("Pedido grande demais.", null)); return; }
            byte[] body = new byte[length];
            int got = 0, n;
            while (got < length && (n = in.read(body, got, length - got)) > 0) got += n;
            submit(c, form(new String(body, 0, got, StandardCharsets.UTF_8)));
        } else if (first.startsWith("GET / ") || first.startsWith("GET /?") || first.startsWith("GET /index")) {
            Map<String, String> f = new HashMap<>();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^GET /\\?c=(\\d{4})[ &]").matcher(first);
            if (m.find()) f.put("code", m.group(1));   // from the QR code; checked only when the form is sent
            reply(c, 200, page(null, f));
            main.post(() -> { if (running()) listener.opened(); });
        } else {
            reply(c, 404, "");
        }
    }

    private void submit(Socket c, Map<String, String> f) throws IOException {
        if (!code.equals(f.get("code")) || wrong.get() >= 5) {
            if (wrong.incrementAndGet() >= 5) {
                reply(c, 403, page("Código errado muitas vezes. Abra de novo na TV: Ajustes → Adicionar pelo celular.", null));
                main.post(this::stop);
            } else {
                f.remove("code");
                reply(c, 403, page("Código errado. Confira os 4 números que aparecem na TV.", f));
            }
            return;
        }
        String link = f.containsKey("link") ? f.get("link") : "";
        String server = link.isEmpty() ? f.getOrDefault("server", "") : link;
        String name = f.getOrDefault("name", "");
        CountDownLatch done = new CountDownLatch(1);
        String[] err = {null};
        main.post(listener::connecting);
        main.post(() -> iptv.add(name, server, f.getOrDefault("user", ""), f.getOrDefault("pass", ""), e -> {
            err[0] = e;
            done.countDown();
        }));
        boolean answered;
        try { answered = done.await(60, TimeUnit.SECONDS); } catch (InterruptedException e) { answered = false; }
        if (!answered) {
            reply(c, 200, page("A TV ainda está conectando. Olhe na TV se a lista apareceu.", null));
        } else if (err[0] != null) {
            main.post(() -> listener.failed(err[0]));
            reply(c, 200, page(err[0], f));
        } else {
            reply(c, 200, page("✅ Pronto! A lista foi adicionada na TV. Os canais e filmes aparecem lá em alguns minutos. Pode fechar esta página.", null));
            main.post(() -> {
                stop();
                listener.added(name);
            });
        }
    }

    private static Map<String, String> form(String body) {
        Map<String, String> out = new HashMap<>();
        for (String part : body.split("&")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            try {
                out.put(URLDecoder.decode(part.substring(0, eq), "UTF-8"), URLDecoder.decode(part.substring(eq + 1), "UTF-8").trim());
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private static void reply(Socket c, int status, String html) throws IOException {
        byte[] body = html.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + status + (status == 200 ? " OK" : " Error") + "\r\n"
                + "Content-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nConnection: close\r\n"
                + "Content-Length: " + body.length + "\r\n\r\n";
        OutputStream out = c.getOutputStream();
        out.write(head.getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        out.flush();
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /** value="…" with what was already typed: a mistake in one field mustn't empty the others. */
    private static String filled(Map<String, String> f, String key) {
        String v = f.get(key);
        return v == null || v.isEmpty() ? "" : " value=\"" + esc(v) + "\"";
    }

    /** The phone's page: the form (with a message above it and what `f` holds in its fields), or, without `f`, only the message. */
    private static String page(String message, Map<String, String> f) {
        StringBuilder h = new StringBuilder();
        h.append("<!DOCTYPE html><html lang=pt-BR><head><meta charset=utf-8><meta name=viewport content=\"width=device-width,initial-scale=1\">")
                .append("<title>Free My TV · Adicionar lista</title><style>")
                .append("body{font:17px -apple-system,Roboto,sans-serif;background:#111;color:#f2f2f7;margin:0;padding:24px;max-width:520px}")
                .append("h1{font-size:24px;margin:0 0 6px}p{color:#aeaeb2;line-height:1.4}label{display:block;margin:16px 0 6px;font-weight:600}")
                .append("input{box-sizing:border-box;width:100%;padding:14px;border-radius:12px;border:1px solid #3a3a3c;background:#1c1c1e;color:#fff;font-size:17px}")
                .append("button{margin-top:22px;width:100%;padding:16px;border:0;border-radius:14px;background:#fff;color:#000;font-size:18px;font-weight:700}")
                .append(".or{text-align:center;margin:18px 0 0;color:#8e8e93}.msg{background:#2c2c2e;padding:14px;border-radius:12px;color:#fff}")
                .append("</style></head><body><h1>Adicionar lista IPTV</h1>")
                .append("<p>Os dados que o seu provedor enviou. Vão direto para a TV e ficam salvos só nela.</p>");
        if (message != null) h.append("<p class=msg>").append(esc(message)).append("</p>");
        if (f != null) {
            // The TV takes some seconds to reach the provider: the button says so, and a second tap doesn't send it again.
            h.append("<form method=post action=/add autocomplete=off onsubmit=\"var b=document.getElementById('go');b.disabled=true;b.style.opacity=.6;b.textContent='Conectando… aguarde'\">")
                    .append("<label>Código que aparece na TV</label><input name=code inputmode=numeric maxlength=4 required").append(filled(f, "code")).append(">")
                    .append("<label>Link M3U completo</label><input name=link type=url placeholder=\"http://servidor:8080/get.php?username=…\" autocapitalize=off spellcheck=false").append(filled(f, "link")).append(">")
                    .append("<p class=or>ou preencha separado</p>")
                    .append("<label>Servidor</label><input name=server placeholder=\"http://servidor:8080\" autocapitalize=off spellcheck=false").append(filled(f, "server")).append(">")
                    .append("<label>Usuário</label><input name=user autocapitalize=off autocorrect=off spellcheck=false").append(filled(f, "user")).append(">")
                    .append("<label>Senha</label><input name=pass type=password autocapitalize=off>")
                    .append("<label>Nome da lista (opcional)</label><input name=name placeholder=\"Lista da casa\"").append(filled(f, "name")).append(">")
                    .append("<button id=go>Enviar para a TV</button></form>");
        }
        return h.append("</body></html>").toString();
    }

    /** The TV's IPv4 address on the home network (Wi-Fi or cable). */
    static String localAddress() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}

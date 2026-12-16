package com.sith.os;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** One question to one of the AIs in Linux, and its answer. None gets tools: they can only answer with text. */
final class Ai {
    interface Done { void said(String answer, String error); }
    static final int CLAUDE = 0, AGY = 1, CODEX = 2, LOCAL = 3;
    static final String[] NAMES = {"Claude", "Antigravity", "Codex", "Local"}, PROGRAMS = {"claude", "agy", "codex", "ollama"};
    /** What sets each one up in a terminal. */
    static final String[] SETUP = {"claude", "agy", "codex", "sith-ai setup"};
    private static final String[] ASK = {"cd /tmp && exec claude -p \"$1\" --output-format text --tools \"\" --strict-mcp-config --no-session-persistence", "mkdir -p /tmp/ask && cd /tmp/ask && exec agy -p \"$1\" --output-format text",
        "mkdir -p /tmp/ask && cd /tmp/ask && rm -f answer && codex exec --skip-git-repo-check --ephemeral --sandbox read-only -o answer \"$1\" >&2 && cat answer", "exec sith-ai ask \"$1\""};

    private volatile Process run; private volatile boolean over;
    static boolean ready(Context c, int who) { return Linux.ready(c) && Linux.has(c, PROGRAMS[who]); }
    /** Asks off the main thread; done is called there too, unless stopped first. */
    static Ai ask(final Context app, final int who, final String text, final int seconds, final Done done) {
        final Ai a = new Ai();
        new Thread(() -> {
            String out = "", err = "";
            try {
                final Process p = Linux.quiet(app, ASK[who], text); a.run = p; if (a.over) p.destroy();
                Thread late = new Thread(() -> { try { if (!p.waitFor(seconds, TimeUnit.SECONDS)) p.destroy(); } catch (InterruptedException ignored) {} }, "sith-ai-limit"); late.setDaemon(true); late.start();
                ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; InputStream in = p.getInputStream(); for (int n; o.size() < 200000 && (n = in.read(b)) > 0; ) o.write(b, 0, n); out = o.toString("UTF-8"); p.waitFor(); err = Linux.quietError(app);
            } catch (IOException e) { err = e.getMessage() == null ? "" : e.getMessage(); } catch (InterruptedException e) { return; }
            if (!a.over) { a.over = true; done.said(out.trim(), err); }
        }, "sith-ai").start();
        return a;
    }
    void stop() { over = true; final Process p = run; if (p != null) new Thread(p::destroy, "sith-ai-stop").start(); }
    static boolean signIn(String said) { String a = said.toLowerCase(Locale.ROOT); for (String s : new String[]{"log in", "login", "logged in", "sign in", "authenticat", "api key", "unauthorized", "401"}) if (a.contains(s)) return true; return false; }
    /** Why there was no useful answer, for the user. */
    static String trouble(int who, String said) {
        String a = said.toLowerCase(Locale.ROOT), n = who == LOCAL ? "The local model" : NAMES[who];
        if (who != LOCAL && signIn(a)) return n + " needs you to sign in. Open it in the terminal once, then try again.";
        if (a.contains("limit") || a.contains("quota") || a.contains("exhausted")) return "Your " + n + " account has reached its limit for now. Try another one.";
        if (who != LOCAL && (a.contains("resolve") || a.contains("network") || a.contains("connect"))) return n + " couldn't be reached. Check the connection and try again.";
        return n + " didn't answer. Try again.";
    }
    private Ai() {}
}

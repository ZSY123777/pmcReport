package com.poi.modelprodsales;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 把宏源码拆成模块头和各个过程，方便只下发改过的过程。
 * 哈希与 VBA 的短哈希一致：djb2，按 UTF-16 码元，模 2^32，八位小写十六进制。
 */
public final class ModelProdSalesMacroParts {

    private ModelProdSalesMacroParts() {
    }

    public static final class Split {
        public final String header;
        public final String headerHash;
        public final List<Proc> procs;

        Split(String header, List<Proc> procs) {
            this.header = header;
            this.headerHash = hash(header);
            this.procs = procs;
        }
    }

    public static final class Proc {
        public final String name;
        public final String text;
        public final String hash;

        Proc(String name, String text) {
            this.name = name;
            this.text = text;
            this.hash = hash(text);
        }
    }

    public static Split split(String source) {
        String norm = source == null ? "" : source.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = norm.split("\n", -1);
        StringBuilder header = new StringBuilder();
        List<Proc> procs = new ArrayList<Proc>();
        int i = 0;
        boolean seenProc = false;
        while (i < lines.length) {
            String name = procName(lines[i]);
            if (name.isEmpty()) {
                if (!seenProc && !lines[i].startsWith("Attribute VB_")) {
                    if (header.length() > 0) {
                        header.append('\n');
                    }
                    header.append(lines[i]);
                }
                i++;
                continue;
            }
            seenProc = true;
            int start = i;
            String kind = endKind(lines[i]);
            i++;
            while (i < lines.length && !isEnd(lines[i], kind)) {
                i++;
            }
            int end = i < lines.length ? i : lines.length - 1;
            StringBuilder body = new StringBuilder();
            for (int k = start; k <= end; k++) {
                if (body.length() > 0) {
                    body.append('\n');
                }
                body.append(lines[k]);
            }
            procs.add(new Proc(name, body.toString()));
            i = end + 1;
        }
        return new Split(header.toString(), procs);
    }

    public static String manifest(String source, String rev) {
        Split split = split(source);
        StringBuilder sb = new StringBuilder();
        sb.append("REV ").append(rev == null ? "" : rev).append('\n');
        sb.append("HEADER ").append(split.headerHash).append('\n');
        for (Proc proc : split.procs) {
            sb.append("PROC ").append(proc.hash).append(' ').append(proc.name).append('\n');
        }
        return sb.toString();
    }

    public static String parts(String source, List<String> names) {
        Split split = split(source);
        Map<String, Proc> byName = new LinkedHashMap<String, Proc>();
        for (Proc proc : split.procs) {
            byName.put(proc.name, proc);
        }
        StringBuilder sb = new StringBuilder();
        if (names != null) {
            for (String raw : names) {
                String name = raw == null ? "" : raw.trim();
                if (name.isEmpty()) {
                    continue;
                }
                if ("__header__".equals(name)) {
                    sb.append("@@@HEADER\n");
                    sb.append(split.header);
                    if (!split.header.isEmpty()) {
                        sb.append('\n');
                    }
                    sb.append("@@@END\n");
                    continue;
                }
                Proc proc = byName.get(name);
                if (proc == null) {
                    sb.append("@@@MISSING ").append(name).append('\n');
                    continue;
                }
                sb.append("@@@PROC ").append(proc.name).append('\n');
                sb.append(proc.text).append('\n');
                sb.append("@@@END\n");
            }
        }
        return sb.toString();
    }

    /** 与 VBA 短哈希相同。 */
    public static String hash(String text) {
        String value = text == null ? "" : text;
        long h = 5381L;
        for (int i = 0; i < value.length(); i++) {
            h = h * 33L + value.charAt(i);
            h = h & 0xFFFFFFFFL;
        }
        return String.format(Locale.ROOT, "%08x", h);
    }

    private static String procName(String line) {
        String t = line == null ? "" : line.trim();
        if (t.isEmpty() || t.charAt(0) == '\'') {
            return "";
        }
        t = stripPrefix(t, "Public ");
        t = stripPrefix(t, "Private ");
        t = stripPrefix(t, "Friend ");
        t = stripPrefix(t, "Static ");
        String rest;
        if (t.startsWith("Sub ")) {
            rest = t.substring(4);
        } else if (t.startsWith("Function ")) {
            rest = t.substring(9);
        } else if (t.startsWith("Property Get ") || t.startsWith("Property Let ") || t.startsWith("Property Set ")) {
            int sp = t.indexOf(' ', t.indexOf(' ') + 1);
            rest = sp < 0 ? "" : t.substring(sp + 1);
        } else {
            return "";
        }
        rest = rest.trim();
        int cut = rest.length();
        int paren = rest.indexOf('(');
        int space = rest.indexOf(' ');
        if (paren >= 0) {
            cut = paren;
        }
        if (space >= 0 && space < cut) {
            cut = space;
        }
        return rest.substring(0, cut).trim();
    }

    private static String stripPrefix(String text, String prefix) {
        return text.startsWith(prefix) ? text.substring(prefix.length()).trim() : text;
    }

    private static String endKind(String line) {
        String t = line.trim();
        t = stripPrefix(t, "Public ");
        t = stripPrefix(t, "Private ");
        t = stripPrefix(t, "Friend ");
        t = stripPrefix(t, "Static ");
        if (t.startsWith("Function ")) {
            return "Function";
        }
        if (t.startsWith("Property ")) {
            return "Property";
        }
        return "Sub";
    }

    private static boolean isEnd(String line, String kind) {
        return line != null && line.trim().equals("End " + kind);
    }
}

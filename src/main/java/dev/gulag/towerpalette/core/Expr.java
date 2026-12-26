package dev.gulag.towerpalette.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static dev.gulag.towerpalette.core.Lang.t;

/**
 * Formula matematica compilata, con la sintassi delle espressioni WorldEdit.
 * I confronti valgono 1 o 0; una formula e' "vera" quando il risultato e' maggiore di 0.
 */
public final class Expr {
    public static final int X = 0, Y = 1, Z = 2, R = 3, A = 4, H = 5, U = 6, V = 7, RANDOM = 8, VARS = 9;
    public static final int MAX_LENGTH = 1000;
    private static final List<String> NAMES = List.of("x", "y", "z", "r", "a", "h", "u", "v");
    private static final int MAX_DEPTH = 60;

    private interface Node { double eval(double[] v); }

    private final Node root;

    private Expr(Node root) { this.root = root; }

    public double eval(double[] vars) { return root.eval(vars); }

    public boolean test(double[] vars) { return root.eval(vars) > 0; }

    public static Expr parse(String source) {
        if (source == null || source.isBlank()) throw new IllegalArgumentException(t("Empty formula", "Formula vuota"));
        if (source.length() > MAX_LENGTH) throw new IllegalArgumentException(t("Formula too long (max ", "Formula troppo lunga (max ") + MAX_LENGTH + ")");
        Parser p = new Parser(source.toLowerCase(Locale.ROOT));
        Node n = p.ternary();
        p.skip();
        if (p.pos < p.s.length()) throw p.error(t("unexpected character '", "carattere inatteso '") + p.s.charAt(p.pos) + "'");
        return new Expr(n);
    }

    private static final class Parser {
        final String s;
        int pos, depth;

        Parser(String s) { this.s = s; }

        IllegalArgumentException error(String m) {
            return new IllegalArgumentException(t("Formula, position ", "Formula, posizione ") + (pos + 1) + ": " + m);
        }

        void skip() { while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++; }

        boolean eat(String token) {
            skip();
            if (!s.startsWith(token, pos)) return false;
            pos += token.length();
            return true;
        }

        void expect(String token) { if (!eat(token)) throw error(t("missing '", "manca '") + token + "'"); }

        Node ternary() {
            if (++depth > MAX_DEPTH) throw error(t("too many nested levels", "troppi livelli annidati"));
            Node result = or();
            if (eat("?")) {
                Node cond = result;
                Node a = ternary();
                expect(":");
                Node b = ternary();
                result = v -> cond.eval(v) > 0 ? a.eval(v) : b.eval(v);
            }
            depth--;
            return result;
        }

        Node or() {
            Node l = and();
            while (eat("||")) { Node a = l, b = and(); l = v -> a.eval(v) > 0 || b.eval(v) > 0 ? 1 : 0; }
            return l;
        }

        Node and() {
            Node l = equality();
            while (eat("&&")) { Node a = l, b = equality(); l = v -> a.eval(v) > 0 && b.eval(v) > 0 ? 1 : 0; }
            return l;
        }

        Node equality() {
            Node l = compare();
            while (true) {
                Node a = l;
                if (eat("==")) { Node b = compare(); l = v -> a.eval(v) == b.eval(v) ? 1 : 0; }
                else if (eat("!=")) { Node b = compare(); l = v -> a.eval(v) != b.eval(v) ? 1 : 0; }
                else if (eat("~=")) { Node b = compare(); l = v -> Math.abs(a.eval(v) - b.eval(v)) < 1e-7 ? 1 : 0; }
                else return l;
            }
        }

        Node compare() {
            Node l = sum();
            while (true) {
                Node a = l;
                if (eat("<=")) { Node b = sum(); l = v -> a.eval(v) <= b.eval(v) ? 1 : 0; }
                else if (eat(">=")) { Node b = sum(); l = v -> a.eval(v) >= b.eval(v) ? 1 : 0; }
                else if (eat("<")) { Node b = sum(); l = v -> a.eval(v) < b.eval(v) ? 1 : 0; }
                else if (eat(">")) { Node b = sum(); l = v -> a.eval(v) > b.eval(v) ? 1 : 0; }
                else return l;
            }
        }

        Node sum() {
            Node l = product();
            while (true) {
                Node a = l;
                if (eat("+")) { Node b = product(); l = v -> a.eval(v) + b.eval(v); }
                else if (eat("-")) { Node b = product(); l = v -> a.eval(v) - b.eval(v); }
                else return l;
            }
        }

        Node product() {
            Node l = unary();
            while (true) {
                Node a = l;
                if (eat("*")) { Node b = unary(); l = v -> a.eval(v) * b.eval(v); }
                else if (eat("/")) { Node b = unary(); l = v -> a.eval(v) / b.eval(v); }
                else if (eat("%")) { Node b = unary(); l = v -> a.eval(v) % b.eval(v); }
                else return l;
            }
        }

        Node unary() {
            if (++depth > MAX_DEPTH) throw error(t("too many nested levels", "troppi livelli annidati"));
            Node n;
            if (eat("-")) { Node a = unary(); n = v -> -a.eval(v); }
            else if (eat("+")) n = unary();
            else if (eat("!")) { Node a = unary(); n = v -> a.eval(v) > 0 ? 0 : 1; }
            else {
                n = primary();
                if (eat("^")) { Node a = n, b = unary(); n = v -> Math.pow(a.eval(v), b.eval(v)); }
            }
            depth--;
            return n;
        }

        Node primary() {
            skip();
            if (pos >= s.length()) throw error(t("incomplete formula", "formula incompleta"));
            char c = s.charAt(pos);
            if (eat("(")) { Node n = ternary(); expect(")"); return n; }
            int start = pos;
            if (Character.isDigit(c) || c == '.') {
                while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) pos++;
                try {
                    double d = Double.parseDouble(s.substring(start, pos));
                    return v -> d;
                } catch (NumberFormatException e) { throw error(t("invalid number", "numero non valido")); }
            }
            while (pos < s.length() && (Character.isLetterOrDigit(s.charAt(pos)) || s.charAt(pos) == '_')) pos++;
            String id = s.substring(start, pos);
            if (id.isEmpty()) throw error(t("unexpected character '", "carattere inatteso '") + c + "'");
            if (eat("(")) return call(id);
            int index = NAMES.indexOf(id);
            if (index >= 0) return v -> v[index];
            return switch (id) {
                case "pi" -> v -> Math.PI;
                case "e" -> v -> Math.E;
                case "true" -> v -> 1;
                case "false" -> v -> 0;
                default -> throw error(t("unknown variable '", "variabile sconosciuta '") + id + "'");
            };
        }

        Node call(String id) {
            List<Node> args = new ArrayList<>();
            if (!eat(")")) {
                do args.add(ternary()); while (eat(","));
                expect(")");
            }
            int n = args.size();
            Node a = n > 0 ? args.get(0) : null, b = n > 1 ? args.get(1) : null, c = n > 2 ? args.get(2) : null;
            return switch (id + "/" + n) {
                case "sin/1" -> v -> Math.sin(a.eval(v));
                case "cos/1" -> v -> Math.cos(a.eval(v));
                case "tan/1" -> v -> Math.tan(a.eval(v));
                case "asin/1" -> v -> Math.asin(a.eval(v));
                case "acos/1" -> v -> Math.acos(a.eval(v));
                case "atan/1" -> v -> Math.atan(a.eval(v));
                case "sqrt/1" -> v -> Math.sqrt(a.eval(v));
                case "cbrt/1" -> v -> Math.cbrt(a.eval(v));
                case "abs/1" -> v -> Math.abs(a.eval(v));
                case "floor/1" -> v -> Math.floor(a.eval(v));
                case "ceil/1" -> v -> Math.ceil(a.eval(v));
                case "round/1" -> v -> Math.floor(a.eval(v) + 0.5);
                case "exp/1" -> v -> Math.exp(a.eval(v));
                case "ln/1", "log/1" -> v -> Math.log(a.eval(v));
                case "log10/1" -> v -> Math.log10(a.eval(v));
                case "atan2/2" -> v -> Math.atan2(a.eval(v), b.eval(v));
                case "min/2" -> v -> Math.min(a.eval(v), b.eval(v));
                case "max/2" -> v -> Math.max(a.eval(v), b.eval(v));
                case "pow/2" -> v -> Math.pow(a.eval(v), b.eval(v));
                case "mod/2" -> v -> { double x = a.eval(v), m = b.eval(v); return x - m * Math.floor(x / m); };
                case "clamp/3" -> v -> Math.max(b.eval(v), Math.min(c.eval(v), a.eval(v)));
                case "noise/3" -> v -> noise(a.eval(v), b.eval(v), c.eval(v));
                case "random/0" -> v -> v[RANDOM];
                default -> throw error(t("unknown function '", "funzione sconosciuta '") + id + t("' with ", "' con ") + n + t(" arguments", " argomenti"));
            };
        }
    }

    /** Rumore morbido 0..1. */
    private static double noise(double x, double y, double z) {
        double fx = Math.floor(x), fy = Math.floor(y), fz = Math.floor(z);
        double tx = smooth(x - fx), ty = smooth(y - fy), tz = smooth(z - fz);
        int ix = (int) fx, iy = (int) fy, iz = (int) fz;
        double sum = 0;
        for (int i = 0; i < 8; i++) {
            int dx = i & 1, dy = i >> 1 & 1, dz = i >> 2 & 1;
            sum += hash(ix + dx, iy + dy, iz + dz, 0)
                    * (dx == 1 ? tx : 1 - tx) * (dy == 1 ? ty : 1 - ty) * (dz == 1 ? tz : 1 - tz);
        }
        return sum;
    }

    private static double smooth(double t) { return t * t * (3 - 2 * t); }

    /** Valore pseudo-casuale deterministico 0..1 per una cella. */
    public static double hash(int x, int y, int z, int seed) {
        long h = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L ^ seed * 0x27D4EB2F165667C5L;
        h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
        h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
        return ((h ^ h >>> 32) >>> 11) * 0x1.0p-53;
    }
}

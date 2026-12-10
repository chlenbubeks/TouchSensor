package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Arithmetic and channel references only. Evaluating an expression never runs a script. */
final class ChannelExpression {
    static final int MAX_LENGTH = 1024;

    interface Resolver { float read(String node, String channel); }
    private interface Formula { double read(Resolver resolver); }

    static final class Reference {
        public final String node;
        public final String channel;
        final int start;
        final int end;

        Reference(String node, String channel, int start, int end) {
            this.node = node;
            this.channel = channel;
            this.start = start;
            this.end = end;
        }
    }

    private final String source;
    private final Formula formula;
    private final List<Reference> references;

    private ChannelExpression(String source, Formula formula, List<Reference> references) {
        this.source = source;
        this.formula = formula;
        this.references = Collections.unmodifiableList(references);
    }

    static ChannelExpression parse(String source) {
        if (source == null || source.trim().isEmpty() || source.length() > MAX_LENGTH) {
            throw new IllegalArgumentException(tr("Enter a short expression", "Введите короткое выражение"));
        }
        Parser parser = new Parser(source);
        Formula formula = parser.formula(0, 0);
        parser.space();
        if (parser.index != source.length()) throw parser.invalid();
        return new ChannelExpression(source, formula, parser.references);
    }

    List<Reference> references() { return references; }

    float evaluate(Resolver resolver) { return (float) formula.read(resolver); }

    String replacingNode(String oldName, String newName) {
        StringBuilder result = new StringBuilder(source);
        for (int i = references.size() - 1; i >= 0; i--) {
            Reference ref = references.get(i);
            if (ref.node.trim().equalsIgnoreCase(oldName)) {
                result.replace(ref.start, ref.end, "op('" + quote(newName) + "')['" + quote(ref.channel) + "']");
            }
        }
        return result.toString();
    }

    private static String quote(String value) {
        return value.replace("\\", "\\\\").replace("'", "\\'");
    }

    private static final class Parser {
        final String text;
        final List<Reference> references = new ArrayList<>();
        int index;

        Parser(String text) { this.text = text; }

        Formula formula(int minimum, int depth) {
            if (depth > 48) throw invalid();
            Formula left;
            if (take('+')) left = formula(3, depth + 1);
            else if (take('-') || take('−')) {
                Formula child = formula(3, depth + 1);
                left = r -> -child.read(r);
            } else left = term(depth);
            for (;;) {
                space();
                if (index == text.length()) return left;
                char symbol = text.charAt(index);
                int priority;
                switch (symbol) {
                    case '+': case '-': case '−': priority = 1; break;
                    case '*': case '/': case '%': priority = 2; break;
                    case '^': priority = 4; break;
                    default: return left;
                }
                if (priority < minimum) return left;
                index++;
                Formula right = formula(priority + (symbol == '^' ? 0 : 1), depth + 1);
                Formula before = left;
                left = resolver -> arithmetic(symbol, before.read(resolver), right.read(resolver));
            }
        }

        Formula term(int depth) {
            space();
            int start = index;
            if (take('(')) {
                Formula child = formula(0, depth + 1);
                require(')');
                return child;
            }
            if (index == text.length()) throw invalid();
            char ch = text.charAt(index);
            if (Character.isDigit(ch) || ch == '.') {
                while (index < text.length() && (Character.isDigit(text.charAt(index)) || text.charAt(index) == '.')) index++;
                if (index < text.length() && (text.charAt(index) == 'e' || text.charAt(index) == 'E')) {
                    index++;
                    if (index < text.length() && (text.charAt(index) == '+' || text.charAt(index) == '-')) index++;
                    while (index < text.length() && Character.isDigit(text.charAt(index))) index++;
                }
                double number;
                try { number = Double.parseDouble(text.substring(start, index)); }
                catch (NumberFormatException error) { throw invalid(); }
                if (!Double.isFinite(number)) throw invalid();
                return r -> number;
            }
            String name = word();
            if (take('.')) return reference(name, word(), start);
            if (!take('(')) {
                if (name.equalsIgnoreCase("pi")) return r -> Math.PI;
                throw invalid();
            }
            if (name.equalsIgnoreCase("op")) {
                String node = quoted();
                require(')');
                require('[');
                String channel = quoted();
                require(']');
                return reference(node, channel, start);
            }
            Formula a = formula(0, depth + 1);
            if (take(',')) {
                Formula b = formula(0, depth + 1);
                require(')');
                switch (name.toLowerCase(Locale.ROOT)) {
                    case "min": return r -> Math.min(a.read(r), b.read(r));
                    case "max": return r -> Math.max(a.read(r), b.read(r));
                    case "pow": return r -> Math.pow(a.read(r), b.read(r));
                    default: throw invalid();
                }
            }
            require(')');
            switch (name.toLowerCase(Locale.ROOT)) {
                case "sin": return r -> Math.sin(a.read(r));
                case "cos": return r -> Math.cos(a.read(r));
                case "abs": return r -> Math.abs(a.read(r));
                case "sqrt": return r -> Math.sqrt(a.read(r));
                case "floor": return r -> Math.floor(a.read(r));
                case "round": return r -> Math.rint(a.read(r));
                default: throw invalid();
            }
        }

        Formula reference(String node, String channel, int start) {
            if (node.isEmpty() || channel.isEmpty() || references.size() >= 48) throw invalid();
            references.add(new Reference(node, channel, start, index));
            return r -> r.read(node, channel);
        }

        String word() {
            space();
            int start = index;
            if (index == text.length() || !(Character.isLetter(text.charAt(index)) || text.charAt(index) == '_')) throw invalid();
            index++;
            while (index < text.length() && (Character.isLetterOrDigit(text.charAt(index)) || text.charAt(index) == '_')) index++;
            return text.substring(start, index);
        }

        String quoted() {
            space();
            if (index == text.length() || (text.charAt(index) != '\'' && text.charAt(index) != '"')) throw invalid();
            char quote = text.charAt(index++);
            StringBuilder token = new StringBuilder();
            while (index < text.length()) {
                char next = text.charAt(index++);
                if (next == quote) return token.toString();
                if (next == '\\' && index < text.length()) next = text.charAt(index++);
                token.append(next);
            }
            throw invalid();
        }

        void space() { while (index < text.length() && Character.isWhitespace(text.charAt(index))) index++; }

        boolean take(char wanted) {
            space();
            if (index < text.length() && text.charAt(index) == wanted) {
                index++;
                return true;
            }
            return false;
        }

        void require(char wanted) { if (!take(wanted)) throw invalid(); }

        IllegalArgumentException invalid() {
            return new IllegalArgumentException(tr("Expression error near character ",
                    "Ошибка выражения около символа ") + (index + 1));
        }
    }

    private static double arithmetic(char operation, double left, double right) {
        switch (operation) {
            case '+': return left + right;
            case '-': case '−': return left - right;
            case '*': return left * right;
            case '/': return left / right;
            case '%': return left % right;
            case '^': return Math.pow(left, right);
            default: throw new AssertionError(operation);
        }
    }
}

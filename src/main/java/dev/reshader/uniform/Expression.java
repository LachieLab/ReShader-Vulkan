package dev.reshader.uniform;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Parser and evaluator for the expression language of pack-defined ("custom") uniforms.
 *
 * <p>Every value is a vector of one to four doubles; booleans are 0 or 1. Nodes own their result
 * array, so evaluating an expression allocates nothing.
 */
public final class Expression {
	/** Resolves identifiers that are not functions. */
	public interface Scope {
		/** Returns the node for a variable, or null if the name is unknown. */
		Node variable(String name);
	}

	/** Per-evaluation inputs shared by all expressions of a pack. */
	public static final class Clock {
		/** Seconds since the previous evaluation. */
		public double deltaSeconds;
	}

	public abstract static class Node {
		public final int size;
		protected final double[] value;

		protected Node(int size) {
			this.size = size;
			this.value = new double[size];
		}

		/** Evaluates the node; the returned array is owned by the node. */
		public abstract double[] eval();
	}

	public static final class ParseException extends Exception {
		public ParseException(String message) {
			super(message);
		}
	}

	private final String text;
	private final Scope scope;
	private final Clock clock;
	private int pos;

	private Expression(String text, Scope scope, Clock clock) {
		this.text = text;
		this.scope = scope;
		this.clock = clock;
	}

	public static Node parse(String text, Scope scope, Clock clock) throws ParseException {
		Expression parser = new Expression(text, scope, clock);
		Node node = parser.parseOr();
		parser.skipSpace();
		if (parser.pos < text.length()) throw parser.error("unexpected '" + text.charAt(parser.pos) + "'");
		return node;
	}

	public static Node constant(double v) {
		return new Const(v);
	}

	// Lexing -------------------------------------------------------------------------------------

	private ParseException error(String message) {
		return new ParseException(message + " at column " + (this.pos + 1) + " of \"" + this.text + "\"");
	}

	private void skipSpace() {
		while (this.pos < this.text.length() && Character.isWhitespace(this.text.charAt(this.pos))) this.pos++;
	}

	private boolean accept(String op) {
		this.skipSpace();
		if (!this.text.startsWith(op, this.pos)) return false;
		this.pos += op.length();
		return true;
	}

	/** Accepts a single-character operator that is not the prefix of a two-character one. */
	private boolean acceptSingle(char op, char notFollowedBy) {
		this.skipSpace();
		if (this.pos >= this.text.length() || this.text.charAt(this.pos) != op) return false;
		if (this.pos + 1 < this.text.length() && this.text.charAt(this.pos + 1) == notFollowedBy) return false;
		this.pos++;
		return true;
	}

	private void expect(String op) throws ParseException {
		if (!this.accept(op)) throw this.error("expected '" + op + "'");
	}

	// Grammar ------------------------------------------------------------------------------------

	private Node parseOr() throws ParseException {
		Node left = this.parseAnd();
		while (this.accept("||")) left = new Binary('|', left, this.parseAnd());
		return left;
	}

	private Node parseAnd() throws ParseException {
		Node left = this.parseEquality();
		while (this.accept("&&")) left = new Binary('&', left, this.parseEquality());
		return left;
	}

	private Node parseEquality() throws ParseException {
		Node left = this.parseRelational();
		while (true) {
			if (this.accept("==")) left = new Binary('=', left, this.parseRelational());
			else if (this.accept("!=")) left = new Binary('n', left, this.parseRelational());
			else return left;
		}
	}

	private Node parseRelational() throws ParseException {
		Node left = this.parseAdditive();
		while (true) {
			if (this.accept("<=")) left = new Binary('l', left, this.parseAdditive());
			else if (this.accept(">=")) left = new Binary('g', left, this.parseAdditive());
			else if (this.accept("<")) left = new Binary('<', left, this.parseAdditive());
			else if (this.accept(">")) left = new Binary('>', left, this.parseAdditive());
			else return left;
		}
	}

	private Node parseAdditive() throws ParseException {
		Node left = this.parseMultiplicative();
		while (true) {
			if (this.accept("+")) left = new Binary('+', left, this.parseMultiplicative());
			else if (this.accept("-")) left = new Binary('-', left, this.parseMultiplicative());
			else return left;
		}
	}

	private Node parseMultiplicative() throws ParseException {
		Node left = this.parseUnary();
		while (true) {
			if (this.accept("*")) left = new Binary('*', left, this.parseUnary());
			else if (this.accept("/")) left = new Binary('/', left, this.parseUnary());
			else if (this.accept("%")) left = new Binary('%', left, this.parseUnary());
			else return left;
		}
	}

	private Node parseUnary() throws ParseException {
		if (this.acceptSingle('!', '=')) return new Unary('!', this.parseUnary());
		if (this.accept("-")) return new Unary('-', this.parseUnary());
		if (this.accept("+")) return this.parseUnary();
		return this.parsePostfix();
	}

	private Node parsePostfix() throws ParseException {
		Node node = this.parsePrimary();
		while (true) {
			this.skipSpace();
			if (this.pos + 1 < this.text.length() && this.text.charAt(this.pos) == '.' && Character.isLetter(this.text.charAt(this.pos + 1))) {
				this.pos++;
				int start = this.pos;
				while (this.pos < this.text.length() && Character.isLetterOrDigit(this.text.charAt(this.pos))) this.pos++;
				node = swizzle(node, this.text.substring(start, this.pos));
			} else if (node.size > 1 && this.pos + 1 < this.text.length() && this.text.charAt(this.pos) == '.' && Character.isDigit(this.text.charAt(this.pos + 1))) {
				// A number picks a column of a matrix, or a component of a vector: an element is name.column.row
				int index = this.text.charAt(this.pos + 1) - '0';
				this.pos += 2;
				if (node.size == 16) {
					if (index > 3) throw this.error("a matrix has columns 0 to 3");
					node = new Swizzle(node, new int[]{index * 4, index * 4 + 1, index * 4 + 2, index * 4 + 3});
				} else {
					if (index >= node.size) throw this.error("no component " + index);
					node = new Swizzle(node, new int[]{index});
				}
			} else {
				return node;
			}
		}
	}

	private Node swizzle(Node node, String members) throws ParseException {
		if (members.length() > 4) throw this.error("invalid member '" + members + "'");
		int[] index = new int[members.length()];
		for (int i = 0; i < index.length; i++) {
			int c = switch (members.charAt(i)) {
				case 'x', 'r', 's' -> 0;
				case 'y', 'g', 't' -> 1;
				case 'z', 'b', 'p' -> 2;
				case 'w', 'a', 'q' -> 3;
				default -> -1;
			};
			if (c < 0 || c >= node.size) throw this.error("invalid member '" + members + "'");
			index[i] = c;
		}
		return new Swizzle(node, index);
	}

	private Node parsePrimary() throws ParseException {
		this.skipSpace();
		if (this.pos >= this.text.length()) throw this.error("unexpected end of expression");
		char c = this.text.charAt(this.pos);

		if (c == '(') {
			this.pos++;
			Node inner = this.parseOr();
			this.expect(")");
			return inner;
		}

		if (Character.isDigit(c) || c == '.') {
			int start = this.pos;
			while (this.pos < this.text.length()) {
				char d = this.text.charAt(this.pos);
				boolean exponentSign = (d == '+' || d == '-') && this.pos > start && (this.text.charAt(this.pos - 1) == 'e' || this.text.charAt(this.pos - 1) == 'E');
				if (Character.isDigit(d) || d == '.' || d == 'e' || d == 'E' || exponentSign) this.pos++;
				else break;
			}
			String number = this.text.substring(start, this.pos);
			if (this.pos < this.text.length() && (this.text.charAt(this.pos) == 'f' || this.text.charAt(this.pos) == 'F')) this.pos++;
			try {
				return new Const(Double.parseDouble(number));
			} catch (NumberFormatException e) {
				throw this.error("invalid number '" + number + "'");
			}
		}

		if (Character.isLetter(c) || c == '_') {
			int start = this.pos;
			while (this.pos < this.text.length() && (Character.isLetterOrDigit(this.text.charAt(this.pos)) || this.text.charAt(this.pos) == '_')) this.pos++;
			String name = this.text.substring(start, this.pos);

			this.skipSpace();
			if (this.pos < this.text.length() && this.text.charAt(this.pos) == '(') {
				this.pos++;
				List<Node> args = new ArrayList<>();
				if (!this.accept(")")) {
					do {
						args.add(this.parseOr());
					} while (this.accept(","));
					this.expect(")");
				}
				return this.function(name, args);
			}

			switch (name) {
				case "true":
					return new Const(1.0);
				case "false":
					return new Const(0.0);
				case "pi":
				case "PI":
					return new Const(Math.PI);
				default:
					break;
			}
			Node variable = this.scope.variable(name);
			if (variable == null) throw this.error("unknown variable '" + name + "'");
			return variable;
		}

		throw this.error("unexpected '" + c + "'");
	}

	private Node function(String name, List<Node> args) throws ParseException {
		int n = args.size();
		switch (name) {
			case "vec2", "vec3", "vec4" -> {
				int size = name.charAt(3) - '0';
				int total = 0;
				for (Node a : args) total += a.size;
				if (total != size && !(n == 1 && args.get(0).size == 1)) throw this.error(name + " needs " + size + " components");
				return new Construct(size, args.toArray(new Node[0]));
			}
			case "if" -> {
				if (n < 3 || (n & 1) == 0) throw this.error("if needs condition/value pairs and a final value");
				return new If(args.toArray(new Node[0]));
			}
			case "smooth" -> {
				// smooth([id], value, [fadeUpTime, [fadeDownTime]]). The id, a plain number, is not needed -
				// every call site keeps its own state - but it decides what the arguments after it are.
				boolean id = n == 4 || (n >= 2 && args.get(0) instanceof Const);
				int first = id ? 1 : 0;
				if (n < 1 || n - first > 3) throw this.error("smooth takes 1 to 4 arguments");
				Node value = args.get(first);
				Node up = n - first > 1 ? args.get(first + 1) : null;
				Node down = n - first > 2 ? args.get(first + 2) : null;
				return new Smooth(value, up, down, this.clock);
			}
			case "in" -> {
				if (n < 2) throw this.error("in needs a value and at least one candidate");
				return new In(args.toArray(new Node[0]));
			}
			case "between" -> {
				this.arity(name, n, 3);
				return new Func(name, args);
			}
			case "equals" -> {
				this.arity(name, n, 3);
				return new Func(name, args);
			}
			case "clamp" -> {
				this.arity(name, n, 3);
				return new Func(name, args);
			}
			case "random" -> {
				this.arity(name, n, 0);
				return new Func(name, args);
			}
			case "min", "max" -> {
				if (n < 2) throw this.error(name + " needs at least two arguments");
				return new Func(name, args);
			}
			case "mix", "lerp", "smoothstep" -> {
				// OptiFine's lerp(t, a, b) and Iris's mix(a, b, t) are the same thing asked for in a different order.
				this.arity(name, n, 3);
				return new Func(name, args);
			}
			case "atan2", "pow", "fmod", "mod", "step" -> {
				this.arity(name, n, 2);
				return new Func(name, args);
			}
			case "dot", "distance" -> {
				this.arity(name, n, 2);
				if (args.get(0).size != args.get(1).size) throw this.error(name + " needs two values of the same size");
				return new Func(name, args);
			}
			case "cross" -> {
				this.arity(name, n, 2);
				if (args.get(0).size != 3 || args.get(1).size != 3) throw this.error("cross needs two vec3");
				return new Func(name, args);
			}
			case "sin", "cos", "tan", "asin", "acos", "atan", "torad", "todeg", "abs", "floor", "ceil", "exp", "frac",
				 "log", "round", "signum", "sqrt", "fract", "sign", "trunc", "exp2", "exp10", "log2", "log10",
				 "inversesqrt", "radians", "degrees", "sinh", "cosh", "tanh", "length", "normalize" -> {
				this.arity(name, n, 1);
				return new Func(name, args);
			}
			default -> throw this.error("unknown function '" + name + "'");
		}
	}

	private void arity(String name, int actual, int expected) throws ParseException {
		if (actual != expected) throw this.error(name + " takes " + expected + " argument(s)");
	}

	// Nodes --------------------------------------------------------------------------------------

	private static final class Const extends Node {
		Const(double v) {
			super(1);
			this.value[0] = v;
		}

		@Override
		public double[] eval() {
			return this.value;
		}
	}

	private static final class Unary extends Node {
		private final char op;
		private final Node operand;

		Unary(char op, Node operand) {
			super(operand.size);
			this.op = op;
			this.operand = operand;
		}

		@Override
		public double[] eval() {
			double[] v = this.operand.eval();
			for (int i = 0; i < this.size; i++) this.value[i] = this.op == '-' ? -v[i] : (v[i] == 0.0 ? 1.0 : 0.0);
			return this.value;
		}
	}

	private static final class Binary extends Node {
		private final char op;
		private final Node left;
		private final Node right;

		Binary(char op, Node left, Node right) {
			super(isComparison(op) ? 1 : Math.max(left.size, right.size));
			this.op = op;
			this.left = left;
			this.right = right;
		}

		private static boolean isComparison(char op) {
			return op == '=' || op == 'n' || op == '<' || op == '>' || op == 'l' || op == 'g' || op == '&' || op == '|';
		}

		@Override
		public double[] eval() {
			double[] a = this.left.eval();
			if (this.op == '&' && a[0] == 0.0) {
				this.value[0] = 0.0;
				return this.value;
			}
			if (this.op == '|' && a[0] != 0.0) {
				this.value[0] = 1.0;
				return this.value;
			}
			double[] b = this.right.eval();

			switch (this.op) {
				case '&', '|' -> this.value[0] = b[0] != 0.0 ? 1.0 : 0.0;
				case '=', 'n' -> {
					boolean equal = true;
					int count = Math.max(this.left.size, this.right.size);
					for (int i = 0; i < count; i++) equal &= a[Math.min(i, this.left.size - 1)] == b[Math.min(i, this.right.size - 1)];
					this.value[0] = equal == (this.op == '=') ? 1.0 : 0.0;
				}
				case '<' -> this.value[0] = a[0] < b[0] ? 1.0 : 0.0;
				case '>' -> this.value[0] = a[0] > b[0] ? 1.0 : 0.0;
				case 'l' -> this.value[0] = a[0] <= b[0] ? 1.0 : 0.0;
				case 'g' -> this.value[0] = a[0] >= b[0] ? 1.0 : 0.0;
				default -> {
					for (int i = 0; i < this.size; i++) {
						double x = a[Math.min(i, this.left.size - 1)];
						double y = b[Math.min(i, this.right.size - 1)];
						this.value[i] = switch (this.op) {
							case '+' -> x + y;
							case '-' -> x - y;
							case '*' -> x * y;
							case '/' -> x / y;
							default -> x % y;
						};
					}
				}
			}
			return this.value;
		}
	}

	private static final class Swizzle extends Node {
		private final Node source;
		private final int[] index;

		Swizzle(Node source, int[] index) {
			super(index.length);
			this.source = source;
			this.index = index;
		}

		@Override
		public double[] eval() {
			double[] v = this.source.eval();
			for (int i = 0; i < this.size; i++) this.value[i] = v[this.index[i]];
			return this.value;
		}
	}

	private static final class Construct extends Node {
		private final Node[] parts;

		Construct(int size, Node[] parts) {
			super(size);
			this.parts = parts;
		}

		@Override
		public double[] eval() {
			if (this.parts.length == 1 && this.parts[0].size == 1) {
				double v = this.parts[0].eval()[0];
				for (int i = 0; i < this.size; i++) this.value[i] = v;
				return this.value;
			}
			int o = 0;
			for (Node part : this.parts) {
				double[] v = part.eval();
				for (int i = 0; i < part.size && o < this.size; i++) this.value[o++] = v[i];
			}
			return this.value;
		}
	}

	private static final class If extends Node {
		private final Node[] args;

		If(Node[] args) {
			super(maxSize(args));
			this.args = args;
		}

		private static int maxSize(Node[] args) {
			int size = args[args.length - 1].size;
			for (int i = 1; i < args.length; i += 2) size = Math.max(size, args[i].size);
			return size;
		}

		@Override
		public double[] eval() {
			Node chosen = this.args[this.args.length - 1];
			for (int i = 0; i + 1 < this.args.length; i += 2) {
				if (this.args[i].eval()[0] != 0.0) {
					chosen = this.args[i + 1];
					break;
				}
			}
			double[] v = chosen.eval();
			for (int i = 0; i < this.size; i++) this.value[i] = v[Math.min(i, chosen.size - 1)];
			return this.value;
		}
	}

	private static final class In extends Node {
		private final Node[] args;

		In(Node[] args) {
			super(1);
			this.args = args;
		}

		@Override
		public double[] eval() {
			double v = this.args[0].eval()[0];
			this.value[0] = 0.0;
			for (int i = 1; i < this.args.length; i++) {
				if (this.args[i].eval()[0] == v) {
					this.value[0] = 1.0;
					break;
				}
			}
			return this.value;
		}
	}

	/**
	 * Moves towards its input over time. The fade times are the seconds after which a step change
	 * has been followed almost completely (99%).
	 */
	private static final class Smooth extends Node {
		/** The times given are tenths of the seconds in which the distance to the input halves. */
		private static final double DECAY = Math.log(2.0) / 0.1;

		private final Node input;
		private final Node fadeUp;
		private final Node fadeDown;
		private final Clock clock;
		private boolean initialised;

		Smooth(Node input, Node fadeUp, Node fadeDown, Clock clock) {
			super(input.size);
			this.input = input;
			this.fadeUp = fadeUp;
			this.fadeDown = fadeDown;
			this.clock = clock;
		}

		@Override
		public double[] eval() {
			double[] target = this.input.eval();
			double up = this.fadeUp == null ? 1.0 : this.fadeUp.eval()[0];
			double down = this.fadeDown == null ? up : this.fadeDown.eval()[0];

			if (!this.initialised) {
				this.initialised = true;
				System.arraycopy(target, 0, this.value, 0, this.size);
				return this.value;
			}

			double dt = this.clock.deltaSeconds;
			for (int i = 0; i < this.size; i++) {
				double current = this.value[i];
				double goal = target[i];
				double fade = goal >= current ? up : down;
				if (fade <= 0.0 || Double.isNaN(current)) {
					this.value[i] = goal;
				} else {
					this.value[i] = goal + (current - goal) * Math.exp(-dt * DECAY / fade);
				}
			}
			return this.value;
		}
	}

	private static final class Func extends Node {
		private static final Random RANDOM = new Random();

		private final String name;
		private final Node[] args;

		Func(String name, List<Node> args) {
			super(resultSize(name, args));
			this.name = name;
			this.args = args.toArray(new Node[0]);
		}

		private static int resultSize(String name, List<Node> args) {
			switch (name) {
				case "between", "equals", "random", "length", "distance", "dot" -> {
					return 1;
				}
				default -> {
				}
			}
			int size = 1;
			for (Node a : args) size = Math.max(size, a.size);
			return size;
		}

		private static double at(double[] v, Node node, int i) {
			return v[Math.min(i, node.size - 1)];
		}

		@Override
		public double[] eval() {
			Node[] a = this.args;
			switch (this.name) {
				case "random" -> this.value[0] = RANDOM.nextDouble();
				case "between" -> {
					double x = a[0].eval()[0];
					this.value[0] = x >= a[1].eval()[0] && x <= a[2].eval()[0] ? 1.0 : 0.0;
				}
				case "equals" -> this.value[0] = Math.abs(a[0].eval()[0] - a[1].eval()[0]) <= a[2].eval()[0] ? 1.0 : 0.0;
				case "clamp" -> {
					double[] x = a[0].eval();
					double[] lo = a[1].eval();
					double[] hi = a[2].eval();
					for (int i = 0; i < this.size; i++) this.value[i] = Math.max(at(lo, a[1], i), Math.min(at(hi, a[2], i), at(x, a[0], i)));
				}
				case "min", "max" -> {
					boolean min = this.name.equals("min");
					double[] first = a[0].eval();
					for (int i = 0; i < this.size; i++) this.value[i] = at(first, a[0], i);
					for (int k = 1; k < a.length; k++) {
						double[] v = a[k].eval();
						for (int i = 0; i < this.size; i++) {
							double x = at(v, a[k], i);
							this.value[i] = min ? Math.min(this.value[i], x) : Math.max(this.value[i], x);
						}
					}
				}
				case "mix", "lerp", "smoothstep" -> {
					boolean lerp = this.name.equals("lerp");
					Node first = a[lerp ? 1 : 0];
					Node second = a[lerp ? 2 : 1];
					Node third = a[lerp ? 0 : 2];
					double[] x = first.eval();
					double[] y = second.eval();
					double[] t = third.eval();
					for (int i = 0; i < this.size; i++) {
						double p = at(x, first, i);
						double q = at(y, second, i);
						double r = at(t, third, i);
						if (this.name.equals("smoothstep")) {
							double f = Math.max(0.0, Math.min(1.0, (r - p) / (q - p)));
							this.value[i] = f * f * (3.0 - 2.0 * f);
						} else {
							this.value[i] = p + (q - p) * r;
						}
					}
				}
				case "length" -> {
					double[] x = a[0].eval();
					double sum = 0.0;
					for (int i = 0; i < a[0].size; i++) sum += x[i] * x[i];
					this.value[0] = Math.sqrt(sum);
				}
				case "normalize" -> {
					double[] x = a[0].eval();
					double sum = 0.0;
					for (int i = 0; i < this.size; i++) sum += x[i] * x[i];
					double scale = sum > 0.0 ? 1.0 / Math.sqrt(sum) : 0.0;
					for (int i = 0; i < this.size; i++) this.value[i] = x[i] * scale;
				}
				case "dot", "distance" -> {
					double[] x = a[0].eval();
					double[] y = a[1].eval();
					boolean dot = this.name.equals("dot");
					double sum = 0.0;
					for (int i = 0; i < a[0].size; i++) sum += dot ? x[i] * y[i] : (x[i] - y[i]) * (x[i] - y[i]);
					this.value[0] = dot ? sum : Math.sqrt(sum);
				}
				case "cross" -> {
					double[] x = a[0].eval();
					double[] y = a[1].eval();
					double cx = x[1] * y[2] - x[2] * y[1];
					double cy = x[2] * y[0] - x[0] * y[2];
					double cz = x[0] * y[1] - x[1] * y[0];
					this.value[0] = cx;
					this.value[1] = cy;
					this.value[2] = cz;
				}
				case "atan2", "pow", "fmod", "mod", "step" -> {
					double[] x = a[0].eval();
					double[] y = a[1].eval();
					for (int i = 0; i < this.size; i++) {
						double p = at(x, a[0], i);
						double q = at(y, a[1], i);
						this.value[i] = switch (this.name) {
							case "atan2" -> Math.atan2(p, q);
							case "pow" -> Math.pow(p, q);
							case "step" -> q < p ? 0.0 : 1.0;
							default -> p - q * Math.floor(p / q);
						};
					}
				}
				default -> {
					double[] x = a[0].eval();
					for (int i = 0; i < this.size; i++) {
						double p = x[i];
						this.value[i] = switch (this.name) {
							case "sin" -> Math.sin(p);
							case "cos" -> Math.cos(p);
							case "tan" -> Math.tan(p);
							case "asin" -> Math.asin(p);
							case "acos" -> Math.acos(p);
							case "atan" -> Math.atan(p);
							case "torad", "radians" -> Math.toRadians(p);
							case "todeg", "degrees" -> Math.toDegrees(p);
							case "sinh" -> Math.sinh(p);
							case "cosh" -> Math.cosh(p);
							case "tanh" -> Math.tanh(p);
							case "exp2" -> Math.pow(2.0, p);
							case "exp10" -> Math.pow(10.0, p);
							case "log2" -> Math.log(p) / Math.log(2.0);
							case "log10" -> Math.log10(p);
							case "inversesqrt" -> 1.0 / Math.sqrt(p);
							case "trunc" -> p < 0.0 ? Math.ceil(p) : Math.floor(p);
							case "abs" -> Math.abs(p);
							case "floor" -> Math.floor(p);
							case "ceil" -> Math.ceil(p);
							case "exp" -> Math.exp(p);
							case "frac", "fract" -> p - Math.floor(p);
							case "log" -> Math.log(p);
							case "round" -> Math.rint(p);
							case "signum", "sign" -> Math.signum(p);
							default -> Math.sqrt(p);
						};
					}
				}
			}
			return this.value;
		}
	}
}

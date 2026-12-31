// Runtime driver for the Java extraction of CompCert's Cexec interpreter
// (proof-ninja/java-extraction-targets#3).
//
//   java DriverCompcert            run the hand-built test programs
//   java DriverCompcert FILE.sexp  run a dump of `ccomp -interp -dump-csyntax`
//
// It mirrors driver/Interp.ml of CompCert at its default settings, so that
// the output can be compared with `ccomp -interp FILE.c` line by line:
// - it takes the first transition that do_step offers (mode First);
// - it prints each observable event and the termination like trace level 1;
// - printf is the only external function; it formats its arguments like
//   Interp.ml, prints the result, and returns its length. Any other external
//   function gets stuck, as in Interp.ml;
// - the exit status is the return value of main, or 126 when stuck.
//
// This file is derived from driver/Interp.ml of CompCert, by Xavier Leroy,
// Copyright Institut National de Recherche en Informatique et en Automatique.
// Interp.ml is under the INRIA Non-Commercial License Agreement only, so this
// file is distributed under the same license (compcert/LICENSE-INRIA), not
// under the LGPL-2.1 of this repository.
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DriverCompcert {

  // ---- conversions between extracted data and Java values ----

  static BigInteger posToBig(Cexec1.positive p) {
    BigInteger r = BigInteger.ZERO;
    int bit = 0;
    while (!(p instanceof Cexec1.positive.XH)) {
      if (p instanceof Cexec1.positive.XI x) { r = r.setBit(bit); p = x.XI0; }
      else p = ((Cexec1.positive.XO) p).XO0;
      bit++;
    }
    return r.setBit(bit);
  }

  static BigInteger zToBig(Cexec1.z z) {
    if (z instanceof Cexec1.z.Zpos p) return posToBig(p.Zpos0);
    if (z instanceof Cexec1.z.Zneg n) return posToBig(n.Zneg0).negate();
    return BigInteger.ZERO;
  }

  static Cexec1.positive bigToPos(BigInteger n) {
    Cexec1.positive p = new Cexec1.positive.XH();
    for (int bit = n.bitLength() - 2; bit >= 0; bit--)
      p = n.testBit(bit) ? new Cexec1.positive.XI(p) : new Cexec1.positive.XO(p);
    return p;
  }

  static Cexec1.z bigToZ(BigInteger n) {
    int s = n.signum();
    if (s == 0) return new Cexec1.z.Z0();
    return s > 0 ? new Cexec1.z.Zpos(bigToPos(n)) : new Cexec1.z.Zneg(bigToPos(n.negate()));
  }

  static Cexec1.z zOf(long n) { return bigToZ(BigInteger.valueOf(n)); }

  static boolean isTrue(Cexec1.bool b) { return b instanceof Cexec1.bool.True; }

  static String str(Cexec1.string s) {
    StringBuilder sb = new StringBuilder();
    while (s instanceof Cexec1.string.String0 c) {
      Cexec1.ascii.Ascii a = (Cexec1.ascii.Ascii) c.String00;
      Cexec1.bool[] bits = {a.Ascii0, a.Ascii1, a.Ascii2, a.Ascii3,
                                   a.Ascii4, a.Ascii5, a.Ascii6, a.Ascii7};
      int ch = 0;
      for (int i = 0; i < 8; i++) if (isTrue(bits[i])) ch |= 1 << i;
      sb.append((char) ch);
      s = c.String01;
    }
    return sb.toString();
  }

  static List<Object> toJavaList(Cexec1.list l) {
    List<Object> out = new ArrayList<>();
    while (l instanceof Cexec1.list.Cons c) { out.add(c.Cons0); l = c.Cons1; }
    return out;
  }

  static Cexec1.list fromJavaList(List<?> xs) {
    Cexec1.list l = new Cexec1.list.Nil();
    for (int i = xs.size() - 1; i >= 0; i--) l = new Cexec1.list.Cons(xs.get(i), l);
    return l;
  }

  static Cexec1.prod pair(Object a, Object b) { return new Cexec1.prod.Pair(a, b); }

  // Binary.binary_float (64 or 32 bits) to a Java double; exact for both.
  static double toDouble(Cexec1.binary_float0 f) {
    if (f instanceof Cexec1.binary_float0.B754_zero0 z) return isTrue(z.B754_zero00) ? -0.0 : 0.0;
    if (f instanceof Cexec1.binary_float0.B754_infinity0 i)
      return isTrue(i.B754_infinity00) ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
    if (f instanceof Cexec1.binary_float0.B754_finite0 x) {
      BigDecimal m = new BigDecimal(posToBig(x.B754_finite01));
      int e = zToBig(x.B754_finite02).intValueExact();
      BigDecimal v = e >= 0 ? m.multiply(new BigDecimal(BigInteger.TWO.pow(e)))
                            : m.divide(new BigDecimal(BigInteger.TWO.pow(-e)));
      return isTrue(x.B754_finite00) ? -v.doubleValue() : v.doubleValue();
    }
    return Double.NaN;
  }

  // ---- printing, as in Interp.ml ----

  static Map<BigInteger, String> names = Map.of();

  static String name(Cexec1.positive id) {
    BigInteger n = posToBig(id);
    return names.getOrDefault(n, "$" + n);
  }

  static long int32(Cexec1.z z) { return zToBig(z).intValue(); }      // signed view
  static long int64(Cexec1.z z) { return zToBig(z).longValue(); }

  static String showEventval(Cexec1.eventval v) {
    if (v instanceof Cexec1.eventval.EVint i) return Long.toString(int32(i.EVint0));
    if (v instanceof Cexec1.eventval.EVlong l) return int64(l.EVlong0) + "LL";
    if (v instanceof Cexec1.eventval.EVfloat f) return ocamlFloat15(toDouble(f.EVfloat0));
    if (v instanceof Cexec1.eventval.EVsingle f) return ocamlFloat15(toDouble(f.EVsingle0));
    Cexec1.eventval.EVptr_global g = (Cexec1.eventval.EVptr_global) v;
    long ofs = int64(g.EVptr_global1);
    return "& " + name(g.EVptr_global0) + (ofs == 0 ? "" : String.format("%+d", ofs));
  }

  // OCaml's Printf "%.15F": "%.15g", with a dot added if it looks like an integer.
  static String ocamlFloat15(double d) {
    if (Double.isNaN(d)) return "nan";
    if (Double.isInfinite(d)) return d > 0 ? "infinity" : "neg_infinity";
    String g = formatFloat("%.15", 'g', d);
    return g.contains(".") || g.contains("e") ? g : g + ".";
  }

  static final String[] CHUNK_NAMES = {"bool", "int8s", "int8u", "int16s", "int16u",
      "int32", "int64", "float32", "float64", "any32", "any64"};

  // PrintAST.name_of_chunk
  static String chunkName(Cexec1.memory_chunk c) {
    String n = c.getClass().getSimpleName();
    String[] ctors = {"Mbool", "Mint8signed", "Mint8unsigned", "Mint16signed", "Mint16unsigned",
        "Mint32", "Mint64", "Mfloat32", "Mfloat64", "Many32", "Many64"};
    for (int i = 0; i < ctors.length; i++) if (ctors[i].equals(n)) return CHUNK_NAMES[i];
    return n;
  }

  static String showEvent(Object o) {
    if (o instanceof Cexec1.event.Event_vload e)
      return "volatile load " + chunkName(e.Event_vload0) + "[&" + name(e.Event_vload1)
          + String.format("%+d", int32(e.Event_vload2)) + "] -> " + showEventval(e.Event_vload3);
    if (o instanceof Cexec1.event.Event_vstore e)
      return "volatile store " + chunkName(e.Event_vstore0) + "[&" + name(e.Event_vstore1)
          + String.format("%+d", int32(e.Event_vstore2)) + "] <- " + showEventval(e.Event_vstore3);
    if (o instanceof Cexec1.event.Event_syscall e) {
      List<String> args = new ArrayList<>();
      for (Object a : toJavaList(e.Event_syscall1)) args.add(showEventval((Cexec1.eventval) a));
      return "extcall " + str(e.Event_syscall0) + "(" + String.join(", ", args) + ") -> "
          + showEventval(e.Event_syscall2);
    }
    return o.getClass().getSimpleName();
  }

  // ---- printf, as in Interp.ml (formats of ISO C 99) ----

  static final Pattern CONVERSION = Pattern.compile(
      "(%[-+0# ]*[0-9]*(\\.[0-9]*)?)(|[lhjztL]|hh|ll)([aAcdeEfgGinopsuxX%])");

  static String extractString(Cexec1.mem$ m, Cexec1.positive b, BigInteger ofs) {
    StringBuilder sb = new StringBuilder();
    for (;; ofs = ofs.add(BigInteger.ONE)) {
      Cexec1.option v = Cexec1.load.apply(new Cexec1.memory_chunk.Mint8unsigned())
          .apply(m).apply(b).apply(bigToZ(ofs));
      if (!(v instanceof Cexec1.option.Some s && s.Some0 instanceof Cexec1.val.Vint c)) return null;
      int ch = zToBig(c.Vint0).intValue();
      if (ch == 0) return sb.toString();
      sb.append((char) ch);
    }
  }

  // C printf of one integer conversion. value is the signed or unsigned
  // value as conv requires; flags holds "%", flags, width and precision.
  static String formatInt(String flags, char conv, BigInteger value) {
    Matcher fm = Pattern.compile("%([-+0# ]*)([0-9]*)(?:\\.([0-9]*))?").matcher(flags);
    fm.matches();
    String fl = fm.group(1);
    int width = fm.group(2).isEmpty() ? 0 : Integer.parseInt(fm.group(2));
    Integer prec = fm.group(3) == null ? null : (fm.group(3).isEmpty() ? 0 : Integer.parseInt(fm.group(3)));
    if (conv == 'c') {
      String s = String.valueOf((char) (value.intValue() & 0xff));
      return pad(s, width, fl.contains("-"), false, "");
    }
    int radix = conv == 'o' ? 8 : (conv == 'x' || conv == 'X') ? 16 : 10;
    String digits = value.abs().toString(radix);
    if (conv == 'X') digits = digits.toUpperCase();
    if (prec != null) {
      if (prec == 0 && value.signum() == 0) digits = "";
      while (digits.length() < prec) digits = "0" + digits;
    }
    String prefix = "";
    if (value.signum() < 0) prefix = "-";
    else if (conv == 'd' || conv == 'i') prefix = fl.contains("+") ? "+" : fl.contains(" ") ? " " : "";
    if (fl.contains("#")) {
      if (conv == 'o' && !digits.startsWith("0")) digits = "0" + digits;
      if ((conv == 'x' || conv == 'X') && value.signum() != 0) prefix = conv == 'x' ? "0x" : "0X";
    }
    boolean zero = fl.contains("0") && !fl.contains("-") && prec == null;
    return pad(digits, width, fl.contains("-"), zero, prefix);
  }

  static String pad(String body, int width, boolean left, boolean zero, String prefix) {
    int n = width - body.length() - prefix.length();
    if (n <= 0) return prefix + body;
    String fill = (zero ? "0" : " ").repeat(n);
    if (left) return prefix + body + fill;
    return zero ? prefix + fill + body : fill + prefix + body;
  }

  // C printf of one floating-point conversion (f F e E g G a A). Rounds the
  // exact binary value half-to-even, as glibc and macOS do; Java's Formatter
  // rounds the shortest decimal representation instead, which differs.
  static String formatFloat(String flags, char conv, double d) {
    Matcher fm = Pattern.compile("%([-+0# ]*)([0-9]*)(?:\\.([0-9]*))?").matcher(flags);
    fm.matches();
    String fl = fm.group(1);
    int width = fm.group(2).isEmpty() ? 0 : Integer.parseInt(fm.group(2));
    Integer prec = fm.group(3) == null ? null : (fm.group(3).isEmpty() ? 0 : Integer.parseInt(fm.group(3)));
    boolean neg = d < 0 || (d == 0 && 1 / d < 0);
    String sign = neg ? "-" : fl.contains("+") ? "+" : fl.contains(" ") ? " " : "";
    boolean upper = Character.isUpperCase(conv);
    String body;
    boolean finite = !Double.isNaN(d) && !Double.isInfinite(d);
    if (!finite) {
      body = Double.isNaN(d) ? "nan" : "inf";
      if (Double.isNaN(d)) sign = fl.contains("+") ? "+" : fl.contains(" ") ? " " : "";
    } else if (conv == 'a' || conv == 'A') {
      body = d == 0 ? "0x0p+0" : Double.toHexString(Math.abs(d))
          .replaceFirst("\\.0p", "p").replaceFirst("p(?=[0-9])", "p+");
    } else {
      BigDecimal x = new BigDecimal(Math.abs(d));
      char c = Character.toLowerCase(conv);
      boolean alt = fl.contains("#");
      if (c == 'f') body = fixed(x, prec == null ? 6 : prec, alt);
      else if (c == 'e') body = sci(x, prec == null ? 6 : prec, alt);
      else {
        int p = prec == null ? 6 : prec == 0 ? 1 : prec;
        int ex = x.signum() == 0 ? 0 : exponentAfterRounding(x, p);
        body = (p > ex && ex >= -4) ? fixed(x, p - 1 - ex, alt) : sci(x, p - 1, alt);
        if (!alt) {
          String mant = body, exp = "";
          int k = body.indexOf('e');
          if (k >= 0) { mant = body.substring(0, k); exp = body.substring(k); }
          if (mant.contains(".")) mant = mant.replaceAll("0+$", "").replaceAll("\\.$", "");
          body = mant + exp;
        }
      }
    }
    if (upper) body = body.toUpperCase();
    boolean zero = fl.contains("0") && !fl.contains("-") && finite;
    return pad(body, width, fl.contains("-"), zero, sign);
  }

  static String fixed(BigDecimal x, int prec, boolean alt) {
    String s = x.setScale(prec, java.math.RoundingMode.HALF_EVEN).toPlainString();
    return prec == 0 && alt ? s + "." : s;
  }

  // decimal exponent of x once rounded to p significant digits
  static int exponentAfterRounding(BigDecimal x, int p) {
    BigDecimal r = x.round(new java.math.MathContext(p, java.math.RoundingMode.HALF_EVEN));
    return r.precision() - r.scale() - 1;
  }

  static String sci(BigDecimal x, int prec, boolean alt) {
    int ex;
    String digits;
    if (x.signum() == 0) {
      ex = 0;
      digits = "0".repeat(prec + 1);
    } else {
      BigDecimal r = x.round(new java.math.MathContext(prec + 1, java.math.RoundingMode.HALF_EVEN));
      ex = r.precision() - r.scale() - 1;
      digits = r.unscaledValue().toString();
      while (digits.length() < prec + 1) digits += "0";
      digits = digits.substring(0, prec + 1);
    }
    String mant = digits.substring(0, 1) + (prec > 0 || alt ? "." : "") + digits.substring(1);
    return mant + "e" + (ex < 0 ? "-" : "+") + (Math.abs(ex) < 10 ? "0" : "") + Math.abs(ex);
  }

  static String formatValue(Cexec1.mem$ m, String flags, String length, char conv, Object arg) {
    boolean signed = conv == 'd' || conv == 'i';
    if ("diuoxXc".indexOf(conv) >= 0 && (length.isEmpty() || length.equals("h") || length.equals("hh") || length.equals("l"))) {
      if (!(arg instanceof Cexec1.val.Vint i)) return "<int argument expected>";
      long v = int32(i.Vint0);
      return formatInt(flags, conv, BigInteger.valueOf(signed || conv == 'c' ? v : v & 0xffffffffL));
    }
    if ("diuoxX".indexOf(conv) >= 0 && (length.equals("ll") || length.equals("j"))) {
      if (!(arg instanceof Cexec1.val.Vlong l)) return "<long long argument expected";
      long v = int64(l.Vlong0);
      return formatInt(flags, conv, signed ? BigInteger.valueOf(v) : new BigInteger(Long.toUnsignedString(v)));
    }
    if ("diuoxX".indexOf(conv) >= 0 && (length.equals("z") || length.equals("t"))) {
      if (arg instanceof Cexec1.val.Vint i) {
        long v = int32(i.Vint0);
        return formatInt(flags, conv, BigInteger.valueOf(signed ? v : v & 0xffffffffL));
      }
      if (arg instanceof Cexec1.val.Vlong l) {
        long v = int64(l.Vlong0);
        return formatInt(flags, conv, signed ? BigInteger.valueOf(v) : new BigInteger(Long.toUnsignedString(v)));
      }
      return "<size argument expected>";
    }
    if ("feEgGa".indexOf(conv) >= 0 && (length.isEmpty() || length.equals("l"))) {
      if (!(arg instanceof Cexec1.val.Vfloat f)) return "<float argument expected";
      return formatFloat(flags, conv, toDouble(f.Vfloat0));
    }
    if (conv == 's' && length.isEmpty()) {
      if (!(arg instanceof Cexec1.val.Vptr p)) return "<pointer argument expected>";
      String s = extractString(m, p.Vptr0, zToBig(p.Vptr1));
      return s == null ? "<bad string>" : s;
    }
    if (conv == 'p' && length.isEmpty()) {
      if (arg instanceof Cexec1.val.Vptr p)
        return String.format("<%d%+d>", posToBig(p.Vptr0).intValue(), int32(p.Vptr1));
      if (arg instanceof Cexec1.val.Vint i) return formatInt(flags, 'x', BigInteger.valueOf(int32(i.Vint0) & 0xffffffffL));
      if (arg instanceof Cexec1.val.Vlong l) return formatInt(flags, 'x', new BigInteger(Long.toUnsignedString(int64(l.Vlong0))));
      return "<int or pointer argument expected>";
    }
    return "<unrecognized format>";
  }

  static String doPrintf(Cexec1.mem$ m, String fmt, List<Object> args) {
    StringBuilder sb = new StringBuilder();
    Matcher mt = CONVERSION.matcher(fmt);
    int pos = 0, next = 0;
    while (mt.find(pos)) {
      sb.append(fmt, pos, mt.start());
      char conv = mt.group(4).charAt(0);
      if (conv == '%') sb.append('%');
      else if (next >= args.size()) sb.append("<missing argument>");
      else sb.append(formatValue(m, mt.group(1), mt.group(3), conv, args.get(next++)));
      pos = mt.end();
    }
    sb.append(fmt.substring(pos));
    return sb.toString();
  }

  // ---- the environment given to do_step ----

  // The world of Interp.ml: volatile globals live in the memory of
  // world_program, a copy of the program where volatile globals are
  // ordinary writable ones and the other globals are left uninitialized.
  static Cexec1.world world(Cexec1.genv wge, Cexec1.mem$ m) {
    Cexec1.t0 genv = ((Cexec1.genv.Build_genv) wge).Build_genv0;
    return new Cexec1.world.World(
        name -> args -> new Cexec1.option.None(),
        chunk -> id -> ofs -> {
          if (!(Cexec1.find_symbol.apply(genv).apply(id) instanceof Cexec1.option.Some b))
            return new Cexec1.option.None();
          if (!(Cexec1.load.apply(chunk).apply(m).apply((Cexec1.positive) b.Some0).apply(ofs)
                instanceof Cexec1.option.Some v))
            return new Cexec1.option.None();
          if (!(Cexec1.eventval_of_val.apply(wge).apply((Cexec1.val) v.Some0)
                  .apply(Cexec1.type_of_chunk.apply(chunk)) instanceof Cexec1.option.Some ev))
            return new Cexec1.option.None();
          return new Cexec1.option.Some(pair(ev.Some0, world(wge, m)));
        },
        chunk -> id -> ofs -> ev -> {
          if (!(Cexec1.find_symbol.apply(genv).apply(id) instanceof Cexec1.option.Some b))
            return new Cexec1.option.None();
          if (!(Cexec1.val_of_eventval.apply(wge).apply(ev)
                  .apply(Cexec1.type_of_chunk.apply(chunk)) instanceof Cexec1.option.Some v))
            return new Cexec1.option.None();
          if (!(Cexec1.store.apply(chunk).apply(m).apply((Cexec1.positive) b.Some0).apply(ofs)
                  .apply((Cexec1.val) v.Some0) instanceof Cexec1.option.Some m2))
            return new Cexec1.option.None();
          return new Cexec1.option.Some(world(wge, (Cexec1.mem$) m2.Some0));
        });
  }

  // world_program of Interp.ml
  static Cexec1.program0 worldProgram(Cexec1.program0 p) {
    Cexec1.program0.Build_program bp = (Cexec1.program0.Build_program) p;
    List<Object> defs = new ArrayList<>();
    for (Object o : toJavaList(bp.Build_program0)) {
      Cexec1.prod.Pair d = (Cexec1.prod.Pair) o;
      if (d.Pair1 instanceof Cexec1.globdef.Gvar gv) {
        Cexec1.globvar.Mkglobvar v = (Cexec1.globvar.Mkglobvar) gv.Gvar0;
        Cexec1.globvar v2 = isTrue(v.Mkglobvar3)
            ? new Cexec1.globvar.Mkglobvar(v.Mkglobvar0, v.Mkglobvar1,
                  new Cexec1.bool.False(), new Cexec1.bool.False())
            : new Cexec1.globvar.Mkglobvar(v.Mkglobvar0, new Cexec1.list.Nil(),
                  v.Mkglobvar2, v.Mkglobvar3);
        defs.add(pair(d.Pair0, new Cexec1.globdef.Gvar(v2)));
      } else defs.add(d);
    }
    return new Cexec1.program0.Build_program(fromJavaList(defs), bp.Build_program1,
        bp.Build_program2, bp.Build_program3, bp.Build_program4);
  }

  // convert_external_arg of Interp.ml: like eventval_of_val, but accepts
  // pointers to static globals as well.
  static Cexec1.eventval convertArg(Cexec1.t senv, Object v) {
    if (v instanceof Cexec1.val.Vint i) return new Cexec1.eventval.EVint(i.Vint0);
    if (v instanceof Cexec1.val.Vlong l) return new Cexec1.eventval.EVlong(l.Vlong0);
    if (v instanceof Cexec1.val.Vfloat f) return new Cexec1.eventval.EVfloat(f.Vfloat0);
    if (v instanceof Cexec1.val.Vsingle f) return new Cexec1.eventval.EVsingle(f.Vsingle0);
    if (v instanceof Cexec1.val.Vptr p) {
      Cexec1.option id = ((Cexec1.t.Mksenv) senv).Mksenv2.apply(p.Vptr0);   // invert_symbol
      if (id instanceof Cexec1.option.Some s)
        return new Cexec1.eventval.EVptr_global((Cexec1.positive) s.Some0, p.Vptr1);
    }
    return null;
  }

  // do_external_function name sg senv w args m = Some (((w', t), res), m')
  static Function<Cexec1.string, Function<Cexec1.signature, Function<Cexec1.t,
      Function<Cexec1.world, Function<Cexec1.list, Function<Cexec1.mem$, Cexec1.option>>>>>>
      EXTERNAL = name -> sg -> senv -> w -> args -> m -> {
        List<Object> vargs = toJavaList(args);
        if (!str(name).equals("printf") || vargs.isEmpty()
            || !(vargs.get(0) instanceof Cexec1.val.Vptr fp))
          return new Cexec1.option.None();
        String fmt = extractString(m, fp.Vptr0, zToBig(fp.Vptr1));
        if (fmt == null) return new Cexec1.option.None();
        String out = doPrintf(m, fmt, vargs.subList(1, vargs.size()));
        System.out.print(out);
        System.out.flush();
        List<Object> evargs = new ArrayList<>();
        for (Object a : vargs) {
          Cexec1.eventval ev = convertArg(senv, a);
          if (ev == null) return new Cexec1.option.None();
          evargs.add(ev);
        }
        Cexec1.z len = zOf(out.length());
        Cexec1.event ev = new Cexec1.event.Event_syscall(
            name, fromJavaList(evargs), new Cexec1.eventval.EVint(len));
        return new Cexec1.option.Some(
            pair(pair(pair(w, fromJavaList(List.of(ev))), new Cexec1.val.Vint(len)), m));
      };

  static Function<Cexec1.string, Function<Cexec1.signature, Function<Cexec1.t,
      Function<Cexec1.world, Function<Cexec1.list, Function<Cexec1.mem$, Cexec1.option>>>>>>
      INLINE_ASM = txt -> sg -> senv -> w -> args -> m -> new Cexec1.option.None();

  // ---- the interpreter loop (explore_one of Interp.ml, mode First) ----

  record Result(String status, BigInteger exit, List<String> trace, long steps) {}

  // Time counts from 0, as in Interp.ml (explore_one ... 0); events of the
  // step taken at time t are printed with time t.
  static Result run(Cexec1.option prog, long maxSteps, boolean print) {
    if (!(prog instanceof Cexec1.option.Some sp)) return new Result("no program", null, List.of(), 0);
    Cexec1.option init = Cexec1.do_initial_state.apply((Cexec1.program0) sp.Some0);
    if (!(init instanceof Cexec1.option.Some si)) return new Result("no initial state", null, List.of(), 0);
    Cexec1.prod.Pair gs = (Cexec1.prod.Pair) si.Some0;
    Cexec1.genv ge = (Cexec1.genv) gs.Pair0;
    Cexec1.state s = (Cexec1.state) gs.Pair1;
    Cexec1.program0 wprog = worldProgram((Cexec1.program0) sp.Some0);
    if (!(Cexec1.init_mem.apply(Cexec1.program_of_program.apply(wprog))
          instanceof Cexec1.option.Some wm))
      return new Result("world memory state undefined", null, List.of(), 0);
    Cexec1.world w = world(Cexec1.globalenv0.apply(wprog), (Cexec1.mem$) wm.Some0);
    Function<Cexec1.world, Function<Cexec1.state, Cexec1.list>> step =
        Cexec1.do_step.apply(ge).apply(EXTERNAL).apply(INLINE_ASM);
    List<String> trace = new ArrayList<>();
    for (long time = 0; time < maxSteps; time++) {
      Cexec1.option fin = Cexec1.at_final_state.apply(s);
      if (fin instanceof Cexec1.option.Some f) {
        BigInteger r = BigInteger.valueOf(int32((Cexec1.z) f.Some0));
        if (print) System.out.println("Time " + time + ": program terminated (exit code = " + r + ")");
        return new Result("exit", r, trace, time);
      }
      List<Object> ts = toJavaList(step.apply(w).apply(s));
      boolean stuck = ts.isEmpty();
      for (Object t : ts) if (((Cexec1.transition.TR) t).TR2 instanceof Cexec1.state.Stuckstate) stuck = true;
      if (stuck) {
        if (print) System.out.println("Stuck state\nERROR: Undefined behavior");
        return new Result("stuck", null, trace, time);
      }
      Cexec1.transition.TR tr = (Cexec1.transition.TR) ts.get(0);
      for (Object e : toJavaList(tr.TR1)) {
        String line = showEvent(e);
        trace.add(line);
        if (print) System.out.println("Time " + time + ": observable event: " + line);
        // do_event of Interp.ml: a volatile store changes the world
        if (e instanceof Cexec1.event.Event_vstore vs) {
          Cexec1.option w2 = Cexec1.nextworld_vstore.apply(w).apply(vs.Event_vstore0)
              .apply(vs.Event_vstore1).apply(vs.Event_vstore2).apply(vs.Event_vstore3);
          if (!(w2 instanceof Cexec1.option.Some sw)) throw new IllegalStateException("nextworld_vstore");
          w = (Cexec1.world) sw.Some0;
        }
      }
      s = tr.TR2;
    }
    return new Result("out of steps", null, trace, maxSteps);
  }

  // ---- self test with the hand-built programs ----

  static int failures = 0;

  static void check(String name, Cexec1.option prog, String status, Integer exit) {
    Result r = run(prog, 1_000_000, false);
    boolean ok = r.status.equals(status) && (exit == null || r.exit.intValue() == exit);
    System.out.println((ok ? "OK " : "NG ") + name + ": " + r.status
        + (r.exit != null ? " " + r.exit : "") + ", trace " + r.trace + ", " + r.steps + " steps");
    if (!ok) failures++;
  }

  public static void main(String[] args) throws Exception {
    if (args.length == 1) {
      CsyntaxReader.Program p = CsyntaxReader.read(Path.of(args[0]));
      names = p.names();
      Result r = run(p.program(), Long.MAX_VALUE, true);
      System.exit(switch (r.status) {
        case "exit" -> r.exit.intValue() & 0xff;
        case "stuck" -> 126;
        default -> { System.out.println("ERROR: " + r.status); yield 2; }
      });
    }
    check("p1 return 42", Cexec1.p1, "exit", 42);
    check("p2 sum 1..10", Cexec1.p2, "exit", 55);
    // Like ccomp -interp: external functions other than printf get stuck.
    check("p3 print_int", Cexec1.p3, "stuck", null);
    if (failures > 0) {
      System.out.println(failures + " failed");
      System.exit(1);
    }
    System.out.println("all passed");
  }
}

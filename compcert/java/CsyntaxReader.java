// Reader for the Csyntax dumps written by `ccomp -interp -dump-csyntax FILE`
// (CompCert driver/CsyntaxDump.ml). Builds the objects of the Java
// extraction (class Cexec1) by reflection.
//
// A constructor form (T.C args...) is resolved in the Java type that the
// enclosing constructor expects at that position. Where that type is
// Object (polymorphic fields such as list elements), the interface named T
// is used. The extraction renames clashing constructors by appending digits
// (Ctypes.Tint becomes type.Tint0), so C matches the class named C or C
// followed by digits, with the first letter capitalized.
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CsyntaxReader {

  // ---- S-expressions ----

  record Node(String head, List<Node> args) {
    Node arg(int i) { return args.get(i); }
  }

  static final class Parser {
    final String s;
    int i = 0;
    Parser(String s) { this.s = s; }

    void skip() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

    String atom() {
      int st = i;
      while (i < s.length() && "() \t\r\n".indexOf(s.charAt(i)) < 0) i++;
      if (st == i) throw new IllegalArgumentException("atom expected at " + i);
      return s.substring(st, i);
    }

    Node node() {
      skip();
      if (s.charAt(i) != '(') return new Node(atom(), List.of());
      i++;
      skip();
      String head = atom();
      List<Node> args = new ArrayList<>();
      for (skip(); s.charAt(i) != ')'; skip()) args.add(node());
      i++;
      return new Node(head, args);
    }
  }

  // ---- building extracted objects ----

  static final Map<String, Class<?>> INTERFACES = new HashMap<>();
  static {
    for (Class<?> k : Cexec1.class.getDeclaredClasses())
      if (k.isInterface()) INTERFACES.put(k.getSimpleName(), k);
  }

  static Class<?> ctorClass(Class<?> iface, String coqName) {
    String want = Character.toUpperCase(coqName.charAt(0)) + coqName.substring(1);
    Class<?> found = null;
    for (Class<?> k : iface.getDeclaredClasses()) {
      String n = k.getSimpleName();
      if (n.equals(want)) return k;
      if (n.startsWith(want) && n.substring(want.length()).matches("[0-9]+")) {
        if (found != null) throw new IllegalArgumentException("ambiguous constructor " + coqName + " in " + iface);
        found = k;
      }
    }
    if (found == null) throw new IllegalArgumentException("no constructor " + coqName + " in " + iface.getSimpleName());
    return found;
  }

  static Cexec1.string javaString(String s) {
    Cexec1.string r = new Cexec1.string.EmptyString();
    byte[] bytes = s.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
    for (int j = bytes.length - 1; j >= 0; j--) {
      int ch = bytes[j] & 0xff;
      Cexec1.bool[] bits = new Cexec1.bool[8];
      for (int k = 0; k < 8; k++)
        bits[k] = ((ch >> k) & 1) != 0 ? new Cexec1.bool.True() : new Cexec1.bool.False();
      r = new Cexec1.string.String0(
          new Cexec1.ascii.Ascii(bits[0], bits[1], bits[2], bits[3], bits[4], bits[5], bits[6], bits[7]), r);
    }
    return r;
  }

  static String hexToString(String hex) {
    StringBuilder sb = new StringBuilder();
    for (int j = 0; j < hex.length(); j += 2) sb.append((char) Integer.parseInt(hex.substring(j, j + 2), 16));
    return sb.toString();
  }

  static Object build(Node n, Class<?> expected) {
    switch (n.head()) {
      case "pos": return DriverCompcert.bigToPos(new BigInteger(n.arg(0).head()));
      case "z": return DriverCompcert.bigToZ(new BigInteger(n.arg(0).head()));
      case "N": {
        BigInteger v = new BigInteger(n.arg(0).head());
        return v.signum() == 0 ? new Cexec1.n.N0() : new Cexec1.n.Npos(DriverCompcert.bigToPos(v));
      }
      case "str": return javaString(n.args().isEmpty() ? "" : hexToString(n.arg(0).head()));
      case "true": return new Cexec1.bool.True();
      case "false": return new Cexec1.bool.False();
      case "none": return new Cexec1.option.None();
      case "some": return new Cexec1.option.Some(build(n.arg(0), Object.class));
      case "pair": return new Cexec1.prod.Pair(build(n.arg(0), Object.class), build(n.arg(1), Object.class));
      case "list": {
        Cexec1.list l = new Cexec1.list.Nil();
        for (int j = n.args().size() - 1; j >= 0; j--) l = new Cexec1.list.Cons(build(n.arg(j), Object.class), l);
        return l;
      }
      default: break;
    }
    int dot = n.head().indexOf('.');
    if (dot < 0) throw new IllegalArgumentException("unknown form " + n.head());
    Class<?> iface = expected;
    if (iface == Object.class || !iface.isInterface()) {
      String t = n.head().substring(0, dot);
      iface = INTERFACES.get(t);
      if (iface == null) throw new IllegalArgumentException("no Java type for " + t);
    }
    Class<?> k = ctorClass(iface, n.head().substring(dot + 1));
    Constructor<?>[] cs = k.getDeclaredConstructors();
    if (cs.length != 1) throw new IllegalArgumentException(k + " has " + cs.length + " constructors");
    Class<?>[] ps = cs[0].getParameterTypes();
    if (ps.length != n.args().size())
      throw new IllegalArgumentException(k.getSimpleName() + " takes " + ps.length + " arguments, dump has " + n.args().size());
    Object[] vs = new Object[ps.length];
    for (int j = 0; j < ps.length; j++) vs[j] = build(n.arg(j), ps[j]);
    try {
      return cs[0].newInstance(vs);
    } catch (ReflectiveOperationException ex) {
      throw new RuntimeException(ex);
    }
  }

  // ---- top level ----

  record Program(Cexec1.option program, Map<BigInteger, String> names) {}

  static Program read(Path file) throws IOException {
    Node top = new Parser(Files.readString(file, java.nio.charset.StandardCharsets.ISO_8859_1)).node();
    if (!top.head().equals("program") || top.args().size() != 5)
      throw new IllegalArgumentException("not a program dump");
    Cexec1.list types = (Cexec1.list) build(top.arg(0), Object.class);
    Cexec1.list defs = (Cexec1.list) build(top.arg(1), Object.class);
    Cexec1.list pub = (Cexec1.list) build(top.arg(2), Object.class);
    Cexec1.positive main = (Cexec1.positive) build(top.arg(3), Object.class);
    Map<BigInteger, String> names = new HashMap<>();
    for (Node p : top.arg(4).args())
      names.put(new BigInteger(p.arg(0).arg(0).head()),
                p.arg(1).args().isEmpty() ? "" : hexToString(p.arg(1).arg(0).head()));
    Cexec1.res r = Cexec1.make_program.apply(types).apply(defs).apply(pub).apply(main);
    Cexec1.option prog = r instanceof Cexec1.res.OK ok
        ? new Cexec1.option.Some(ok.OK0) : new Cexec1.option.None();
    return new Program(prog, names);
  }
}

Require Coqlib Integers Maps.
Require Corelib.extraction.Extraction.
Extraction Language Java.
Set Extraction Output Directory "out/slice1".
Extraction "Slice1.java"
  Integers.Int.add Integers.Int.mul Integers.Int.divs Integers.Int.repr Integers.Int.signed
  Integers.Int64.add Integers.Int64.mul
  Maps.PTree.get Maps.PTree.set Maps.PTree.remove Maps.PTree.elements Maps.PTree.map
  Maps.ZMap.get Maps.ZMap.set.

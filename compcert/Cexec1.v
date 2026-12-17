From Coq Require DecidableClass.
Require Coqlib Wfsimpl Decidableplus.
Require AST Floats Values Memory Globalenvs Events.
Require Ctypes Csyntax Csem Cexec.
Require Corelib.extraction.Extraction.
Extraction Language Java.
Set Extraction Output Directory "out/cexec1".

(* Same inlining directives as CompCert's extraction/extraction.v. *)
Extraction Inline DecidableClass.Decidable_witness DecidableClass.decide
   Decidableplus.Decidable_and Decidableplus.Decidable_or
   Decidableplus.Decidable_not Decidableplus.Decidable_implies.
Extraction Inline Wfsimpl.Fix Wfsimpl.Fixm.
Extraction NoInline Memory.Mem.valid_pointer.
Extraction Inline Errors.bind Errors.bind2.
Set Extraction AccessOpaque.

Extraction "Cexec1.java"
   Cexec.do_initial_state Cexec.do_step Cexec.at_final_state
   Ctypes.build_composite_env.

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

(* Hand-built Csyntax programs for the self test of java/DriverCompcert.java
   (run without arguments). The differential tests use ASTs dumped by the
   upstream front end instead. *)
Module TestPrograms.
Import Coqlib Integers AST Values Ctypes Cop Csyntax Errors.
From Stdlib Require Import String List.
Import ListNotations.
Local Open Scope string_scope.

Definition tint := Tint I32 Signed noattr.
Definition cint (n: Z) := Csyntax.Eval (Vint (Int.repr n)) tint.
Definition main_id : ident := 1%positive.
Definition x_id : ident := 2%positive.
Definition s_id : ident := 3%positive.
Definition print_id : ident := 4%positive.
Definition var (id: ident) := Evalof (Evar id tint) tint.

Definition mkmain (vars: list (ident * type)) (body: statement) : globdef fundef type :=
  Gfun (Internal {| fn_return := tint; fn_callconv := cc_default;
                    fn_params := []; fn_vars := vars; fn_body := body |}).

Definition prog_of (defs: list (ident * globdef fundef type)) : option program :=
  match make_program [] defs [main_id] main_id with
  | OK p => Some p
  | Error _ => None
  end.

(* int main(void) { return 42; } *)
Definition p1 := prog_of [(main_id, mkmain [] (Sreturn (Some (cint 42))))].

(* int main(void) { int x, s; s = 0; x = 1;
                    while (x <= 10) { s = s + x; x++; } return s; } *)
Definition p2 := prog_of [(main_id, mkmain [(x_id, tint); (s_id, tint)]
  (Ssequence (Sdo (Eassign (Evar s_id tint) (cint 0) tint))
  (Ssequence (Sdo (Eassign (Evar x_id tint) (cint 1) tint))
  (Ssequence
     (Swhile (Ebinop Ole (var x_id) (cint 10) tint)
        (Ssequence (Sdo (Eassign (Evar s_id tint) (Ebinop Oadd (var s_id) (var x_id) tint) tint))
                   (Sdo (Epostincr Incr (Evar x_id tint) tint))))
     (Sreturn (Some (var s_id)))))))].

(* extern int print_int(int);
   int main(void) { int x; x = 7; print_int(x); print_int(x * 6); return 0; } *)
Definition print_ty := Tfunction [tint] tint cc_default.
Definition call_print (a: expr) :=
  Sdo (Ecall (Evalof (Evar print_id print_ty) print_ty) (Econs a Enil) tint).
Definition p3 := prog_of [
  (print_id, Gfun (External (EF_external "print_int" (mksignature [Xint] Xint cc_default))
                            [tint] tint cc_default));
  (main_id, mkmain [(x_id, tint)]
  (Ssequence (Sdo (Eassign (Evar x_id tint) (cint 7) tint))
  (Ssequence (call_print (var x_id))
  (Ssequence (call_print (Ebinop Omul (var x_id) (cint 6) tint))
     (Sreturn (Some (cint 0)))))))].
End TestPrograms.

(* make_program rebuilds prog_comp_env, which the AST dumps leave out. *)
Extraction "Cexec1.java"
   Cexec.do_initial_state Cexec.do_step Cexec.at_final_state
   Ctypes.build_composite_env Ctypes.make_program
   TestPrograms.p1 TestPrograms.p2 TestPrograms.p3.

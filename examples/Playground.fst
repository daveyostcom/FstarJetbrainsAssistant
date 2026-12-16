module Playground

open FStar.List.Tot
open FStar.Tactics.V2

(* ============================================================================
 * 1. Basics: syntax highlighting, hover types, Go to Definition, completion
 * ============================================================================ *)

let abs_int x =
  if x >= 0 then x else -x

let clamp lo hi x =
  if x < lo then lo
  else if x > hi then hi
  else x

(* Hover over `append` or `length` (or Cmd+Click / Cmd+B) to test LSP hover
 * and Go to Definition into the F* standard library. *)
let list_append_length (#a:Type) (xs ys:list a)
  : Lemma (length (append xs ys) == length xs + length ys)
  = append_length xs ys


(* ============================================================================
 * 2. Incremental verification & inductive proofs
 *    Put the cursor after each definition and press Ctrl+. (Verify to Cursor).
 * ============================================================================ *)

let rec factorial n =
  if n = 0 then 1
  else n * factorial (n - 1)

let rec sum_to n =
  if n = 0 then 0
  else n + sum_to (n - 1)

let rec sum_to_formula n =
  if n = 0 then ()
  else sum_to_formula (n - 1)


(* ============================================================================
 * 3. Lax-verify vs full verification & diagnostics
 *    Uncomment `broken_claim` below to test:
 *      - Ctrl+Shift+. (Lax-Verify to Cursor): turns blue (typechecks, skips Z3)
 *      - Ctrl+.       (Verify to Cursor):     turns red  (Z3 rejects the claim)
 * ============================================================================ *)

(*
let broken_claim (x:int) : Lemma (x + 1 > x + 2) = ()
*)


(* ============================================================================
 * 4. Tactic proof states (F* Proof State tool window)
 *    Open the right-hand "F* Proof State" tool window, run Verify Whole File
 *    (Ctrl+; Ctrl+V) or Verify to Cursor (Ctrl+.) past `tactic_demo`, then
 *    place the cursor on each `assert (...) by (` line to watch live goals
 *    update (F* attaches tactic `dump` states to the enclosing `assert` line).
 * ============================================================================ *)

let tactic_demo x y =
  assert (x + y > 1) by (
    dump "single goal";
    smt ()
  );
  assert (x + y > 1 /\ x * y > 0) by (
    split ();
    dump "two subgoals after split";
    smt ();
    smt ()
  )


(* ============================================================================
 * 5. Cancelling a long Z3 query & restarting the solver
 *    Uncomment `slow_solver_test` below, run Verify Whole File (Ctrl+; Ctrl+V)
 *    to see the amber hourglass icon and "F*: Checking..." in the status bar,
 *    then press Ctrl+; Ctrl+X (Cancel Current Verification) or Ctrl+; Ctrl+C
 *    (Restart Z3 / F* Solver) to abort Z3 while keeping sections 1-4 green.
 * ============================================================================ *)

(*
#push-options "--z3rlimit 400 --fuel 8 --ifuel 4"
let slow_solver_test (a b c d : pos)
  : Lemma ((a + b) * (c + d) * (a + c) * (b + d) >= 16 * a * b * c * d)
  = ()
#pop-options
*)

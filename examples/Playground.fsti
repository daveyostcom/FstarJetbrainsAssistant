module Playground

(** Absolute value is always non-negative. *)
val abs_int : x:int -> y:nat{y == x \/ y == -x}

(** Clamps [x] into the closed interval [[lo, hi]]. *)
val clamp : lo:int -> hi:int{lo <= hi} -> x:int -> r:int{lo <= r /\ r <= hi}

(** Standard recursive factorial on natural numbers. *)
val factorial : nat -> pos

(** Sum of integers 0 + 1 + ... + n. *)
val sum_to : nat -> nat

(** Closed-form Gaussian sum identity proved by induction. *)
val sum_to_formula : n:nat -> Lemma (2 * sum_to n == n * (n + 1))

(** Tactic-proved conjunction showcasing live proof-state dumps. *)
val tactic_demo : x:int -> y:int -> Lemma
  (requires x > 0 /\ y > 0)
  (ensures x + y > 1 /\ x * y > 0)

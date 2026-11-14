(ns com.fulcrologic.guardrails.malli.core
  "bb-only shim: guardrails' real core doesn't load in babashka, so under bb
  (where bb/ comes first on the classpath) >defn is plain defn and the gspec
  vector is dropped. The JVM and CLJS builds use the real library.")

(def => :ret)

(defn- strip-gspec
  "Drop the gspec vector that follows the arg vector: [args] [gspec] body."
  [forms]
  (let [[pre [args & more]] (split-with (complement vector?) forms)]
    (concat pre [args] (if (vector? (first more)) (rest more) more))))

(defmacro >defn [& forms] `(defn ~@(strip-gspec forms)))
(defmacro >defn- [& forms] `(defn- ~@(strip-gspec forms)))

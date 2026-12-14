(ns hooks.threading
  "One step per line in a threading form that spans lines: `(-> x (f) (g))`
  on one line is fine; once it breaks, every step starts its own line. The
  first value may stay beside the macro. cond-> steps are test/form pairs,
  so a pair shares a line."
  (:require [clj-kondo.hooks-api :as api]))

(def pairs? '#{cond-> cond->>})

(defn one-per-line [{:keys [node]}]
  (let [[op x & steps] (:children node)
        sym   (api/sexpr op)
        steps (cond->> steps
                ;; as-> names its binding after the value
                (= 'as-> sym) rest
                (pairs? (symbol (name sym))) (take-nth 2))
        multi? (not= (:row (meta node)) (:end-row (meta node)))]
    (when (and multi? (seq steps))
      (let [taken (atom #{(:row (meta x))})]
        (doseq [s steps
                :let [r (:row (meta s))]]
          (if (contains? @taken r)
            (api/reg-finding! (assoc (meta s)
                                     :message (str "one step per line in a multi-line " sym)
                                     :type :winterval/threading-one-per-line))
            (swap! taken conj r)))))
    nil))

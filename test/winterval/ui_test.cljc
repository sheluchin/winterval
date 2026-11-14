(ns winterval.ui-test
  (:require [fulcro-spec.core :refer [specification behavior component assertions =>]]
            [winterval.ui :as sut]))

(def families
  "Class patterns that set the same CSS property; two from one family = conflict."
  {:gap          #"^gap-"
   :height       #"^(h-|size-)"
   :padding-y    #"^py-"
   :font-size    #"^text-(xs|sm|base|lg|xl|\dxl)$"
   :text-color   #"^text-(foreground|muted-foreground|primary-foreground|secondary-foreground|card-foreground|destructive|white|primary)$"
   :border-color #"^border-(transparent|input|ring|border)$"
   :background   #"^bg-(primary|secondary|destructive|background|card|muted|transparent)$"})

(defn- combos [{:keys [default] :as r}]
  (let [axes (remove #{:base :default} (keys r))]
    (reduce (fn [acc ax] (for [m acc, opt (keys (r ax))] (assoc m ax opt)))
            [(or default {})] axes)))

(defn- conflicts
  "[component opts family classes] for every recipe combination that sets one
  CSS property twice."
  []
  (for [[component r] sut/recipes
        opts (combos r)
        :let [classes (:class (sut/attrs component opts))]
        [fam re] families
        :let [hits (filter #(re-find re %) classes)]
        :when (> (count hits) 1)]
    [component opts fam hits]))

(specification {:covers {`winterval.ui/recipes "ed60e6"}} "recipes"
  (assertions
    "never set the same CSS property twice for any option combination (no tailwind-merge)"
    (conflicts) => []))

(specification {:covers {`winterval.ui/merge-attrs "aa148b,5cfc98" `winterval.ui/class-vec "85fdd5"}} "merge-attrs"
  (assertions
    "concatenates :class values in order"
    (:class (sut/merge-attrs {:class ["a"]} {:class ["b" "c"]})) => ["a" "b" "c"]
    "accepts string, keyword and nested :class values"
    (:class (sut/merge-attrs {:class "a"} {:class :b} {:class [["c"] "d"]})) => ["a" "b" "c" "d"]
    "merges :on handler maps"
    (:on (sut/merge-attrs {:on {:click [[:a]]}} {:on {:change [[:b]]}}))
    => {:click [[:a]] :change [[:b]]}
    "lets later maps replace other keys"
    (:type (sut/merge-attrs {:type "button"} {:type "submit"})) => "submit"
    "skips nil maps"
    (sut/merge-attrs nil {:id "x"} nil) => {:id "x"}))

(specification {:covers {`winterval.ui/attrs "a1686d,1b6894"}} "attrs"
  (let [plain  (sut/attrs :button {})
        chosen (sut/attrs :button {:variant :outline :size :lg :class ["w-full"] :on {:click [[:x]]}})]
    (assertions
      "starts from the component's base attributes"
      (:type plain) => "button"
      "applies each axis's default option when none is given"
      (some #{"bg-primary"} (:class plain)) => "bg-primary"
      "applies the chosen option instead of the default"
      ((juxt #(some #{"bg-background"} %) #(some #{"bg-primary"} %)) (:class chosen))
      => ["bg-background" nil]
      "appends the caller's classes last"
      (last (:class chosen)) => "w-full"
      "keeps the caller's other attributes"
      (:on chosen) => {:click [[:x]]}
      "removes option keys from the result"
      (select-keys chosen [:variant :size]) => {}
      "applies boolean option axes"
      (:aria-current (sut/attrs :tab-trigger {:active? true})) => "page")))

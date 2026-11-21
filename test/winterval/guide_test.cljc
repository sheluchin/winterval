(ns winterval.guide-test
  "Fails when the UI vocabulary changes and the guide doesn't: a new tab,
  outcome, calendar mark or shortcut needs explaining in winterval.guide."
  (:require [clojure.string :as str]
            [fulcro-spec.core :refer [specification assertions =>]]
            [winterval.guide :as sut]
            [winterval.vocab :as v]))

(defn- mentions? [s] (str/includes? (sut/text) s))

(specification {:covers {`winterval.guide/tab-label "d74085,ff7f5b"}} "tab-label"
  (assertions
    "is the tab bar's word for the tab"
    (sut/tab-label :log) => "Progress"
    "is nil for a screen that isn't a tab"
    (sut/tab-label :guide) => nil))

(specification {:covers {`winterval.guide/outcome-term "13b0c2,2b3e34"
                         `winterval.guide/cal-term "90b92b,f61d31"}} "terms"
  (assertions
    "an outcome reads as its mark then its word, as on the buttons"
    (sut/outcome-term :partial) => "~ Partial"
    "a calendar term reads as its mark then its legend word"
    (sut/cal-term :open) => "… In progress"))

(specification {:covers {`winterval.guide/sections "0a59c1"
                         `winterval.guide/text "9dbbe3,4dee70"
                         `winterval.vocab/tabs "d28265"
                         `winterval.vocab/outcomes "0509ba"
                         `winterval.vocab/cal-marks "3c281d"
                         `winterval.vocab/shortcuts "fd4c91"}} "guide stays in sync with the UI"
  (assertions
    "explains every tab, titled with the tab's own label"
    (set (keep (fn [s] (when (:tab s) [(:tab s) (:title s)])) sut/sections))
    => (set (map (fn [[k label]] [k label]) v/tabs))
    "only links to screens that exist"
    (every? v/screens (keep :tab sut/sections)) => true
    "names every outcome with its mark"
    (every? #(mentions? (sut/outcome-term %)) v/outcome-order) => true
    "explains every calendar mark"
    (every? #(mentions? (sut/cal-term %)) (keys v/cal-marks)) => true
    ;; shortcuts need no check: the guide renders v/shortcuts directly
    "has unique section ids and no empty sections"
    [(apply distinct? (map :id sut/sections)) (every? (comp seq :items) sut/sections)] => [true true]
    "keeps every line short enough to scan (under 240 characters)"
    (every? #(< (count %) 240) (mapcat :items sut/sections)) => true))

(specification {:covers {`winterval.guide/section-line "6b7fe8,8e528a" `winterval.vocab/page-sections "ce549e"}} "section-line"
  (assertions
    "names a page's sections in the bar's order and words"
    (sut/section-line :plan)
    => "The row under the title shows one part of the page at a time: Plan, Sessions or Past plans. Tap one to show it."
    "is in the guide for every page split into sections"
    (every? (fn [tab] (some #{(sut/section-line tab)} (mapcat :items sut/sections))) (keys v/page-sections)) => true))

(specification {:covers {`winterval.guide/quickstart "57415c"}} "quickstart"
  (assertions
    "is at most 7 steps, so it fits one phone screen"
    (<= (count sut/quickstart) 7) => true
    "each step is one short line, readable at a glance (under 60 characters)"
    (every? #(< (count %) 60) sut/quickstart) => true
    "says how to log a lift, with the button's own mark and word"
    (boolean (some #(str/includes? (str/replace % (char 160) \space) (sut/outcome-term :done))
                   sut/quickstart)) => true
    "covers setting up the plan, adjusting sets, undo and missed days"
    (every? (fn [w] (some #(str/includes? % w) sut/quickstart)) ["Change plan" "−" "↶" "Missed"]) => true
    "starts with the plan, since everything else follows from it"
    (str/includes? (first sut/quickstart) "Change plan") => true))

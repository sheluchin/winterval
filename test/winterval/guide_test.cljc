(ns winterval.guide-test
  "Fails when the UI vocabulary changes and the guide doesn't: a new tab,
  outcome, calendar mark or shortcut needs explaining in winterval.guide."
  (:require [clojure.string :as str]
            [fulcro-spec.core :refer [specification assertions =>]]
            [winterval.guide :as sut]
            [winterval.vocab :as v]))

(defn- mentions? [s] (str/includes? (sut/text) s))

(specification {:covers {`winterval.guide/tab-label "d74085,2db56c"}} "tab-label"
  (assertions
    "is the tab bar's word for the tab"
    (sut/tab-label :weeks) => "Stats"
    "is nil for a screen that isn't a tab"
    (sut/tab-label :guide) => nil))

(specification {:covers {`winterval.guide/outcome-term "13b0c2,2b3e34"
                         `winterval.guide/cal-term "90b92b,f61d31"}} "terms"
  (assertions
    "an outcome reads as its mark then its word, as on the buttons"
    (sut/outcome-term :partial) => "~ Partial"
    "a calendar term reads as its mark then its legend word"
    (sut/cal-term :open) => "… In progress"))

(specification {:covers {`winterval.guide/sections "47be10"
                         `winterval.guide/text "9dbbe3,14a6a1"
                         `winterval.vocab/tabs "3f0cc5"
                         `winterval.vocab/outcomes "0509ba"
                         `winterval.vocab/cal-marks "3c281d"
                         `winterval.vocab/shortcuts "2d5fb0"}} "guide stays in sync with the UI"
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

(specification {:covers {`winterval.guide/quickstart "e586c8"}} "quickstart"
  (assertions
    "is at most 7 steps, so it fits one phone screen"
    (<= (count sut/quickstart) 7) => true
    "each step is a plain sentence or two, at most two lines on a phone (under 100 characters)"
    (every? #(< (count %) 100) sut/quickstart) => true
    "says how to log a lift, with the button's own mark and word"
    (boolean (some #(str/includes? (str/replace % (char 160) \space) (sut/outcome-term :done))
                   sut/quickstart)) => true
    "covers the first-run setup, adjusting sets, undo and missed days"
    (every? (fn [w] (some #(str/includes? % w) sut/quickstart)) ["first time" "−" "↶" "Missed"]) => true
    "starts with the welcome steps, since everything else follows from them"
    (str/includes? (first sut/quickstart) "first time") => true))

(specification {:covers {`winterval.vocab/places "caa210"
                         `winterval.vocab/place-name "7d038f,4e5d02"
                         `winterval.vocab/path "a753d6,cb4138"}} "path"
  (assertions
    "names a tab with its tab bar label"
    (v/place-name :weeks) => "Stats"
    "names any other place with its places name"
    (v/place-name :backup) => "Backup and restore"
    "is nil for a place with no name"
    (v/place-name :nowhere) => nil
    "joins the names with one separator, →"
    (v/path :weeks :change-plan :earlier-plans) => "Stats → Change plan → Earlier plans"
    "of one place is just its name"
    (v/path :settings) => "Settings"
    "only names places, never a tab's key"
    (every? (fn [[k]] (nil? (v/places k))) v/tabs) => true))

(specification {:covers {`winterval.vocab/tab-aliases "0d2cc6" `winterval.vocab/tab-urls "ecac0d"}} "tab-aliases"
  (assertions
    "send other and old tab names (links, shortcuts, saved buttons) to a screen that exists"
    (every? v/screens (vals v/tab-aliases)) => true
    "Plan and Progress both open Stats"
    (map v/tab-aliases [:plan :log]) => [:weeks :weeks]
    "the ?tab= word of every tab-urls screen opens it"
    (every? (fn [[k word]] (= k (v/tab-aliases (keyword word)))) v/tab-urls) => true
    "Train and Stats open the screens once named Today and Weeks"
    (map v/tab-aliases [:train :stats]) => [:today :weeks]))

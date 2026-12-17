(ns winterval.vocab
  "Every user-facing word and mark that more than one screen uses: the views
  render from it and winterval.guide explains from it, so a rename here
  changes both. guide_test fails if the guide stops covering any of it."
  (:require [clojure.string :as str]
            [com.fulcrologic.guardrails.malli.core :refer [>defn =>]]))

(def outcomes
  "Rule 1: the same mark, word and variant wherever an outcome appears."
  {:done    {:label "Done"    :mark "✓" :button {:variant :secondary}           :badge {:variant :secondary}}
   ;; not a button: logging fewer sets than prescribed makes a lift Partial
   :partial {:label "Partial" :mark "~" :button {:variant :outline}             :badge {:variant :outline}}})

(def outcome-order [:done :partial])

(def tabs
  "[key label keyboard-key] for the tab bar, in order. The keys are older
  than the labels (Train was Today, Stats was Weeks) and stay, so stored
  state and old links keep working."
  [[:today "Train" "1"] [:weeks "Stats" "2"] [:settings "Settings" "3"]])

(def tab-urls
  "The ?tab= word for a screen whose key isn't its label's word; any other
  screen's is its key's name."
  {:today "train" :weeks "stats"})

(def tab-aliases
  "Other tab names that open a screen: the ?tab= words of tab-urls, and old
  names in ?tab= links, home-screen shortcuts and buttons saved before Plan
  and Progress became Weeks, and Today and Weeks became Train and Stats."
  (into {:plan :weeks :log :weeks}
        (map (fn [[k word]] [(keyword word) k]))
        tab-urls))

(def places
  "Names of the places that messages, hints and the guide point to with
  `path`, besides the tabs: the Change plan button and editor, and headings
  inside screens. The views title those places from here, so a pointer
  can't name something that isn't there."
  {:change-plan   "Change plan"
   :earlier-plans "Earlier plans"
   :bells         "Bells"
   :backup        "Backup and restore"
   :unreadable    "Unreadable data"})

(>defn place-name
  "What the app calls place `k`: a tab key's tab bar label, else its
  `places` name; nil for neither."
  [k]
  [:keyword => [:maybe :string]]
  (or (some (fn [[t label]] (when (= t k) label)) tabs) (places k)))

(>defn path
  "Where to find something, in the screen's own words: the place names
  joined by →. (path :weeks :change-plan) is \"Stats → Change plan\"."
  [& ks]
  [[:+ [:fn place-name]] => :string]
  (str/join " → " (map place-name ks)))

(def weekdays
  "[key name] Monday first: the plan editor, Train and the engine's messages."
  [[:mon "Monday"] [:tue "Tuesday"] [:wed "Wednesday"] [:thu "Thursday"]
   [:fri "Friday"] [:sat "Saturday"] [:sun "Sunday"]])

(def effort
  "The 1-10 difficulty on a logged lift: its name, the ends of the scale,
  and how lists show it ({n} is the number)."
  {:label "Difficulty" :low "1 easy" :high "10 all-out" :shown "Difficulty {n}/10"})

(def themes
  "[key label] for Settings' theme choice; the guide names each."
  [[:dark "Dark"] [:light "Light"] [:auto "Match phone"]])

(def week-views
  "[key label] for the Stats chart card: the work chart, or the month
  calendar in its place."
  [[:chart "Chart"] [:month "Month"]])

(def measures
  "[key label] for what the Stats chart measures per week."
  [[:kg "Weight"] [:min "Minutes"] [:reps "Reps"]])

(def chart-ranges
  "[key label] for how much time the Stats chart shows; the first is the default."
  [[:3m "3M"] [:6m "6M"] [:1y "1Y"] [:2y "2Y"] [:all "All"]])

(def screens
  "Every screen ?tab= can open: the tabs plus the guide."
  (conj (set (map first tabs)) :guide))

(def cal-marks
  "Calendar day marks: the outcome marks plus the two states a calendar adds."
  {:done    {:mark "✓" :label "Done"}
   :partial {:mark "~" :label "Partial"}
   :open    {:mark "…" :label "In progress"}
   :planned {:mark "·" :label "Planned"}})

(def cal-legend-order [:done :partial :planned])

(def shortcuts
  "[keys what] for the keyboard; the guide and Settings list these."
  [["1–3" "Switch tab"]
   ["?" "Open this guide"]
   ["Space" "Start timer / finish a set"]
   ["d" "Log the next lift Done"]
   ["u  or  Ctrl+Z" "Undo"]
   ["Esc" "Stop timer, close a message"]])

(def backup-every-days
  "Train reminds you to back up once the last backup is this many days old."
  7)

(def backup-nudge
  "Train's backup reminder; {n} is the days since the last backup."
  {:never  "Not backed up yet"
   :ago    "Last backup {n} days ago"
   :button "Back up"})

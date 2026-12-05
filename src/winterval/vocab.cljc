(ns winterval.vocab
  "Every user-facing word and mark that more than one screen uses: the views
  render from it and winterval.guide explains from it, so a rename here
  changes both. guide_test fails if the guide stops covering any of it.")

(def outcomes
  "Rule 1: the same mark, word and variant wherever an outcome appears."
  {:done    {:label "Done"    :mark "✓" :button {:variant :secondary}           :badge {:variant :secondary}}
   ;; not a button: logging fewer sets than prescribed makes a lift Partial
   :partial {:label "Partial" :mark "~" :button {:variant :outline}             :badge {:variant :outline}}})

(def outcome-order [:done :partial])

(def tabs
  "[key label keyboard-key] for the tab bar, in order."
  [[:today "Today" "1"] [:weeks "Weeks" "2"] [:settings "Settings" "3"]])

(def tab-aliases
  "Old tab names that still open a screen: ?tab= links, home-screen
  shortcuts and buttons saved before Plan and Progress became Weeks."
  {:plan :weeks :log :weeks})

(def weekdays
  "[key name] Monday first: the plan editor, Today and the engine's messages."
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
  "[key label] for the Weeks chart card: the work chart, or the month
  calendar in its place."
  [[:chart "Chart"] [:month "Month"]])

(def measures
  "[key label] for what the Weeks chart measures per week."
  [[:kg "Weight"] [:min "Minutes"] [:reps "Reps"]])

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
  "Today reminds you to back up once the last backup is this many days old."
  7)

(def backup-nudge
  "Today's backup reminder; {n} is the days since the last backup."
  {:never  "Not backed up yet"
   :ago    "Last backup {n} days ago"
   :button "Back up"})

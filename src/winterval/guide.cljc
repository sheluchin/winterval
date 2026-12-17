(ns winterval.guide
  "The in-app guide, as data. Words and marks come from winterval.vocab, so
  renames flow through; guide_test fails when a tab, outcome, calendar mark or
  shortcut has no explanation here.

  KEEP THIS CURRENT: any change to what a user sees or does (a new button,
  screen, rule or setting) updates `sections` in the same change."
  (:require [clojure.string :as str]
            [com.fulcrologic.guardrails.malli.core :refer [>defn =>]]
            [winterval.vocab :as v]))

(>defn tab-label
  "The tab bar's word for tab `k`; nil for a screen that isn't a tab."
  [k]
  [:keyword => [:maybe :string]]
  (some (fn [[t label]] (when (= t k) label)) v/tabs))

(>defn outcome-term
  "\"✓ Done\": mark and word, as on the buttons."
  [o]
  [:keyword => :string]
  (let [{:keys [mark label]} (v/outcomes o)] (str mark " " label)))

(>defn cal-term
  "\"· Planned\": a calendar mark and its legend word."
  [k]
  [:keyword => :string]
  (let [{:keys [mark label]} (v/cal-marks k)] (str mark " " label)))

(def quickstart
  "What the ? screen leads with: a few plain steps, one or two lines each.
  `sections` below is the full guide, folded under it."
  ["The first time you open the app, pick your bells, your lifts and two training days."
   "Train shows today's workout. Each lift has its own tab at the top."
   "Tap Start timer. After a short countdown it beeps: that's when you lift."
   ;; non-breaking space: the mark never wraps away from its word
   (str "Finished a lift? Tap " (str/replace (outcome-term :done) " " " ") ". Next time, the plan adds a little more.")
   "Did fewer or more sets than planned? Tap − or + so the log matches what you did."
   "Tapped something by mistake? The ↶ button at the top takes it back."
   "Missed a day, or trained on an extra one? Just do the workout Train shows next."])

(def sections
  "The full guide, in order. :tab ties a section to the tab it explains."
  [{:id    :idea
    :title "How it works"
    :items ["You train on two days a week. Each lift is done on both days: once with a heavier bell, once with a lighter one. Train calls them Day A and Day B."
            "On the light day, the work grows a little each time you finish it: a couple more sets, or a longer ladder. The heavy day stays a bit easier than the light one, so you leave it feeling strong."
            "After several weeks the light day reaches its top. Then you move up a bell: your heavy bell becomes your light one, and the next size up becomes your heavy one."
            (str "Want more than 3 lifts, or more days a week? Add another training day in " (v/path :weeks :change-plan) ", on two other weekdays.")]}
   {:id    :today
    :tab   :today
    :title (tab-label :today)
    :items ["Train shows your next workout. Each lift has a tab at the top, and a ✓ marks the ones you've logged."
            "The little chart beside the week is your whole plan, one bar per week: blue is done, grey is still to come, and amber marks this week. Tap it to open Stats."
            "A lift's card shows the bell, the pace or rest, how many sets and how many reps. Tap (i) to read the workout in plain words."
            "Start timer counts you in, then beeps when it's time to lift. Some lifts go every minute: start a set on each beep."
            "Other lifts rest between sets: tap the Finished button when you put the bell down, and your rest counts down to the next one."
            "Quick ticks warn you just before each beep, so you don't have to watch the screen. You can turn sound and vibration off in Settings."
            "If the phone closes the app mid-timer, open it again: the timer carries on where it was."
            (str "Tap " (outcome-term :done) " when the lift is finished. Did fewer sets than planned? It's marked " (outcome-term :partial)
                 " and the same work comes back next time. That's normal, not a failure.")
            "Want a different variation or bell today? Tap the lift's name or the bell. It only changes today, unless you choose to keep it in the plan."
            (str "After " (outcome-term :done) " you can rate how hard it felt, " (:low v/effort) " to " (:high v/effort)
                 ", and add a note. Both show up in Stats.")
            "Missed a day? Nothing is skipped. That workout waits for you, and the rest of the plan moves back with it."
            (str "Every " v/backup-every-days " days, Train reminds you to back up. Tap " (:button v/backup-nudge) " to save a copy.")]}
   {:id    :weeks
    :tab   :weeks
    :title (tab-label :weeks)
    :items ["Stats shows how your plan is going: which week you're in, when it should finish, and how much you've done compared with the plan."
            "The chart shows each week's work. Blue is done and grey is still to come. Tap a bar to see that week's lifts, results and notes underneath."
            "The line is what the plan set for each week. Miss a day and that week's bar falls short of it; the work moves to a later week, whose bar rises above its line."
            "The faint line under the bars is how hard each week felt, from your ratings."
            (str "The chips above the chart pick how much time it shows: " (str/join ", " (map second v/chart-ranges))
                 ". It opens on " (second (first v/chart-ranges)) " with this week near the start, so most of it is ahead. ‹ and › move back or on by half that.")
            "Over 6 months, each bar is a whole month added up. Tap one to see its first week; the numbers above the chart are always for one week."
            "Faint dashed bars after your plan ends are the Forecast: a guess, assuming each plan you finish is followed by the same lifts one bell up. It isn't a plan until you start one."
            (str "Month shows a calendar instead: " (cal-term :done) ", " (cal-term :partial) " (a lift fell short), "
                 (cal-term :open) " (some lifts logged) and " (cal-term :planned) " for days ahead.")
            (str (v/place-name :change-plan) " is where you change your lifts, bells or training days. New days or bells keep your progress; a different exercise starts a fresh plan.")
            (str "Old plans stay in your history. Find them under " (v/path :change-plan :earlier-plans) ".")]}
   {:id    :settings
    :tab   :settings
    :title (tab-label :settings)
    :items [(str (v/place-name :bells) ": tap the sizes you own, and the plan picks from these. A bell marked • is in use, so change it in "
                 (v/place-name :change-plan) " first.")
            (str "You can also set the rest between sets, the timer's sound and vibration, and the theme: "
                 (str/join ", " (map second v/themes)) ".")
            (str "Your data lives only on this phone. Tap " (:button v/backup-nudge)
                 " now and then to save a copy to Drive, email or another app.")
            "To restore, pick a backup file or paste its text, then tap Restore. This replaces what's on the phone, and ↶ can take it back."
            "Reset everything starts over from the welcome steps. Changed your mind? ↶ Undo reset on that screen brings your data back, until you close the app."]}
   {:id    :undo
    :title "Undo"
    :items ["The ↶ button at the top undoes your last change: a logged lift, a set count, a setting or a new plan."
            "↶ forgets once you close the app. To remove a wrong log after that, open Stats and tap Remove last entry."]}])

(def shortcut-intro "With a keyboard:")

(>defn text
  "Every word the guide shows, for searching and tests."
  []
  [=> :string]
  (str/join "\n" (concat quickstart
                         (mapcat (fn [s] (cons (:title s) (:items s))) sections)
                         [shortcut-intro]
                         (map (fn [[k what]] (str k " " what)) v/shortcuts))))

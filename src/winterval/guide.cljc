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
  "What the ? screen leads with: one short line per step, readable at a
  glance mid-workout. `sections` below is the full guide, folded under it."
  ["First open: three steps pick your bells, lifts and days."
   "Today shows your next session, one lift per tab."
   "Tap Start timer. Ticks count you in; go on the beep."
   ;; non-breaking space: the mark never wraps away from its word
   (str "Finished the lift? Tap " (str/replace (outcome-term :done) " " " ") ".")
   "Did fewer or more sets? Tap − or + to match."
   "Wrong tap? ↶ at the top takes it back."
   "Missed a day, or an extra one? Do the next session."])

(def sections
  "The full guide, in order. :tab ties a section to the tab it explains."
  [{:id    :idea
    :title "The idea"
    :items ["A training day is 1 to 3 kettlebell lifts, each with a light and a heavy bell, done on two weekdays. Day 1A trains lift 1 heavy and lift 2 light; Day 1B swaps them."
            "Want more lifts or more days? Add a second or third training day, each with its own lifts and two weekdays: say swings and cleans on Monday and Thursday (Days 1A and 1B), presses and get-ups on Tuesday and Friday (Days 2A and 2B)."
            "Light days grow a little each time you log them Done. Heavy days stay below that week's light work, so they feel crisp."
            "Each lift is a main exercise and a variation: a swing can be two-hand, one-arm, hand-to-hand or double; a press can be strict, push press, bottoms-up and more."
            "Ballistic lifts (swings, cleans, snatches) add sets done every minute on the minute. Grinds (presses, squats, deadlifts, rows, half get-ups) add ladders or sets with rest."
            "Full get-ups go every minute: one per side at the top of each minute, holding the bell through the rest, a minute added each light day."
            "When the light work reaches its top, the cycle is complete: the heavy bell becomes your new light bell."]}
   {:id    :today
    :tab   :today
    :title (tab-label :today)
    :items ["Today shows one lift at a time, so it fits the screen: the tabs at the top switch lifts, and ✓ marks one logged. After Done, rate it or add a note, then tap Next for the next lift."
            "A small figure of each lift marks it in the tabs, and wherever lifts are listed in Weeks."
            "Each lift's card has four corners that never move: bell top left, pace or rest top right, sets bottom left, reps bottom right. Tap (i) for how to do the lift and about how long it takes."
            "While the timer runs, its card fills the screen and nothing scrolls, so a stray touch can't move it. The top right corner counts down, the bottom left shows your set. Stop timer, Done or the back gesture closes it."
            "The plan is a guide. Tap the lift's name to do another variation today, or the Bell corner for another bell, before or after logging. A dot and the struck-through plan value show what changed."
            "A different variation or bell today doesn't change your progression: that follows the plan and the sets you did. To keep the change, tap Use this in the plan from now on; your progress is kept."
            "Want more or fewer sets today? Before you start, tap − or + in the sets corner: the timer runs that many and Done logs them. Fewer than planned is Partial; more doesn't change your next step."
            "Start timer runs the sets for you: a set at the top of each minute, or your rest between ladders. It counts down 5 seconds with low ticks, then beeps: go."
            "The last 5 seconds of every timed minute or rest tick with a higher sound before the next beep, so you can get set without watching the screen. Sound and vibration can be turned off in Settings."
            (str "Then tap " (outcome-term :done) ". Sets done starts at the planned sets; adjust it with − and + to what you actually did.")
            (str "The planned sets or more moves that lift forward next time. Fewer makes it " (outcome-term :partial)
                 ": next time repeats the same step. Stopping short isn't failing; the sets you did still count.")
            "The sets you log count in your history and charts. Tap the other button to take a tap back."
            "Missed a day? Nothing is skipped: the missed session waits on Today, marked with the day it was planned for, and the later sessions move with it."
            "Extra day? Today always shows the next session, with the day it was planned for. Log it today and the sessions after it move up."
            "Each logged lift has a note field for anything worth remembering: grip, form, how it felt. It saves when you leave the field; clear it to remove the note. Notes show in Weeks."
            (str (:label v/effort) ": tap 1 to 10 for how hard the lift felt, " (:low v/effort) " to " (:high v/effort)
                 ". Tap your pick again to clear it. It shows with the note in Weeks, and doesn't change your progression.")
            "Logged a lift by mistake? Tap Undo on its card to reopen it."
            "After the last lift you get a summary of the session and the day of the next one."
            (str "Once you've logged something, Today reminds you to back up when there's no backup yet or the last one is "
                 v/backup-every-days " days old. Tap " (:button v/backup-nudge) " to save a file to Drive, email or the like.")]}
   {:id    :weeks
    :tab   :weeks
    :title (tab-label :weeks)
    :items ["Weeks shows your plan and every week of it, past and ahead, across every plan you've had. One week is picked: it opens on this week, and the chart, the month calendar and the week card all show that one."
            "At the top: the plan week you're in (as Today counts it), your training weekdays, when the plan started, and each lift with its LIGHT and HEAVY bell, as 12/16. Tap Change plan, or a lift, to edit the plan."
            "Three tiles: Next is the session Today shows. Finish is the projected last session, with how many days it has slipped. Done vs plan is kg done against what this plan's logged sessions asked."
            "Work per week puts every plan on one chart: Weight (kg moved), Minutes (estimated from each lift's timing) or Reps of one lift, any variation. The line above it reads out the picked week."
            "Blue is done, grey to do; the step line is what the plan asked, so a gap between bar and line is plan vs done. Dashed lines mark new plans, amber today. Tap a bar to pick its week; the page scrolls to it."
            "Under the bars, the Effort line is each week's mean rating, 1 to 10, of the lifts the chart counts: in Reps, only that lift's. Unrated weeks have no dot; the line above names the picked week's."
            (str "Month swaps the chart for a calendar of every plan's days: " (cal-term :done) ", " (cal-term :partial)
                 " (a lift fell short), " (cal-term :open) " for a half-logged session, " (cal-term :planned)
                 " for what's ahead. Today has an amber ring.")
            "In Month, a dashed rule marks where a new plan took over, and the picked week is shaded. ‹ and › change month; tap a day to pick its week. Chart switches back."
            "Under the chart, the picked week, named by its dates: logged lifts with their result, note and difficulty, the rest as planned. On Today (or Next, when it's on a later day) marks the session Today shows. ‹ and › step a week."
            "Pick a past week of an earlier plan (left of a New plan line) and the top and tiles describe that plan: how long it ran, its sessions, done vs plan. This week, even a new plan's first, shows the current plan."
            "Sessions always run in order onto your training weekdays. Miss one and it waits; train on an extra day and the next session comes forward. Later ones assume Done, so a Partial lift or a missed day moves them back."
            "Change plan shows each training day as a card. Tap two weekday chips to put it on them; a chip with a small number belongs to that other day, and tapping it moves the weekday here."
            "Each lift row shows its bell on the A and B weekday, so you see HEAVY and LIGHT swap. Tap a lift to pick its exercise, variation and bells; + Add a lift and + Add training day add more."
            "Shape › starts from how many training days, lifts per day and a common weekday layout, keeping lifts you already picked; then tap any weekdays on each day's card."
            "Save stays at the bottom of the screen, with what saving does above it. Other weekdays or bells, or a like-for-like variation (dead clean for clean), keep progress; a different exercise starts a new plan today. Anything to fix shows too."
            "The phone's back gesture steps back through the tabs you opened, and closes Change plan as Cancel does. With changes not saved yet, Change plan stays open: Save plan, or Cancel to drop them."
            "Under Change plan, Earlier plans lists every plan before this one with its dates, lifts and sessions, newest first. Show closes the editor on that plan's last week."]}
   {:id    :settings
    :tab   :settings
    :title (tab-label :settings)
    :items ["Bells: tap each size you have, tap again to drop it; the plan editor offers these. A bell marked • is in your plan: change it in Change plan first."
            "Rest between sets for each lift, and timer beep and vibration."
            (str "Theme: " (str/join ", " (map second v/themes)) ". Match phone follows your phone's light or dark setting.")
            (str "Backup and restore: your data lives only on this phone. " (:button v/backup-nudge)
                 " opens the share sheet to save a backup file to Drive, email or another app; on a computer it downloads the file. Copy text copies it instead.")
            "To restore, choose a backup file (the file picker can open Drive) or paste the text. Restoring replaces this phone's data; ↶ takes it back."
            "Above Backup, a line says whether the phone has agreed to keep your data when it runs low on space. It can only agree when the app is opened over https, as at https://gym.local."
            "Reset everything starts over with the welcome steps; ↶ Undo reset at the top of them takes it back until you close the app."]}
   {:id    :undo
    :title "Undo"
    :items ["The ↶ button in the top bar takes back the last change of any kind: a log, a run of set adjustments on one lift, a setting, a new plan."
            "Other changes also show a short message with its own Undo. ↶ forgets when the app closes; to drop a wrong log after that, Weeks has Remove last entry on the week of your last logged lift."]}])

(def shortcut-intro "With a keyboard:")

(>defn text
  "Every word the guide shows, for searching and tests."
  []
  [=> :string]
  (str/join "\n" (concat quickstart
                         (mapcat (fn [s] (cons (:title s) (:items s))) sections)
                         [shortcut-intro]
                         (map (fn [[k what]] (str k " " what)) v/shortcuts))))

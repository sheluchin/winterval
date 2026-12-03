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

(>defn section-line
  "The guide's line for a page split into sections, naming them as the
  section bar does."
  [tab]
  [:keyword => :string]
  (let [labels (map second (v/page-sections tab))]
    (str "The row under the title shows one part of the page at a time: "
         (str/join ", " (butlast labels)) " or " (last labels) ". Tap one to show it.")))

(def quickstart
  "What the ? screen leads with: one short line per step, readable at a
  glance mid-workout. `sections` below is the full guide, folded under it."
  ["First: Plan → Change plan. Pick lifts, bells, days."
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
            "A small figure of each lift marks it in the tabs, and wherever lifts are listed in Plan and Progress."
            "Each lift's card has four corners that never move: bell top left, pace or rest top right, sets bottom left, reps bottom right. Tap (i) for how to do the lift and about how long it takes."
            "While the timer runs, its card fills the screen and nothing scrolls, so a stray touch can't move it. The top right corner counts down, the bottom left shows your set. Stop timer or Done closes it."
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
            "Each logged lift has a note field for anything worth remembering: grip, form, how it felt. It saves when you leave the field; clear it to remove the note. Notes show in Plan and History."
            (str (:label v/effort) ": tap 1 to 10 for how hard the lift felt, " (:low v/effort) " to " (:high v/effort)
                 ". Tap your pick again to clear it. It shows with the note in Plan and History, and doesn't change your progression.")
            "Logged a lift by mistake? Tap Undo on its card to reopen it."
            "After the last lift you get a summary of the session and the day of the next one."
            (str "Once you've logged something, Today reminds you to back up when there's no backup yet or the last one is "
                 v/backup-every-days " days old. Tap " (:button v/backup-nudge) " to save a file to Drive, email or the like.")]}
   {:id    :plan
    :tab   :plan
    :title (tab-label :plan)
    :items [(section-line :plan)
            "Your plan shows your week, Monday to Sunday: the training day on each weekday, and each lift's bell, HEAVY or LIGHT. A training day's two weekdays swap HEAVY and LIGHT."
            "Change plan shows each training day as a card. Tap two weekday chips to put it on them; a chip with a small number belongs to that other day, and tapping it moves the weekday here."
            "Each lift row shows its bell on the A and B weekday, so you see HEAVY and LIGHT swap. Tap a lift to pick its exercise, variation and bells; + Add a lift and + Add training day add more."
            "Shape › starts from how many training days, lifts per day and which weekdays, keeping lifts you already picked. A plan with nothing logged opens there."
            "Above Save it says what saving does. Other weekdays, other bells, or a like-for-like variation (dead clean for clean) keep your progress; a different exercise starts a new plan today. Anything to fix is listed there too."
            "Sessions always run in order onto your training weekdays. Miss one and it waits; train on an extra day and the next session comes forward, with the rest moving up behind it."
            "Sessions shows one week of the plan at a time, opening on this week; ‹ and › step through the rest. Logged lifts show their result; the rest assume Done, so a Partial lift or a missed day moves later sessions back."
            "Above it, a chart shows this plan's kg moved per week, blue done and grey planned. Tap a week's bar to open that week."
            "Plan history keeps every earlier plan with its dates, lifts and logged lifts, newest first."]}
   {:id    :progress
    :tab   :log
    :title (tab-label :log)
    :items [(section-line :log)
            "Calendar: the tiles show the week you're in, sessions done, and the projected finish date, with how many days it has slipped."
            (str "The calendar marks each training day: " (cal-term :done) ", " (cal-term :partial)
                 " (a lift fell short), " (cal-term :open) " for a half-logged session, " (cal-term :planned)
                 " for what's ahead. Today has an amber ring.")
            "The outlined day's lifts show under the calendar: your next session, until you tap another day."
            "The calendar shows one month at a time, opening on the selected day's; ‹ and › step to the plan's other months."
            "Results: Work per week puts every plan on one chart: Weight (kg moved), Minutes (estimated from each lift's timing) or Reps of one lift, any variation."
            "Blue is done, grey still to do, and the light step line is what the plan asked, so a gap between bar and line is plan vs done. A dashed line marks each new plan, the amber line today."
            "Under it: done vs plan in kg for this plan so far, your mean effort rating, and how many lifts you did another way than planned."
            "Tap a week on the chart to see its lifts below, as done; a dot and \"plan\" show what the plan said when it was different. The week stays picked when you switch measure."]}
   {:id    :settings
    :tab   :settings
    :title (tab-label :settings)
    :items ["Bells you own: the plan editor offers these."
            "Rest between sets for each lift, and timer beep and vibration."
            (str "Theme: " (str/join ", " (map second v/themes)) ". Match phone follows your phone's light or dark setting.")
            (str "Backup and restore: your data lives only on this phone. " (:button v/backup-nudge)
                 " opens the share sheet to save a backup file to Drive, email or another app; on a computer it downloads the file. Copy text copies it instead.")
            "To restore, choose a backup file (the file picker can open Drive) or paste the text. Restoring replaces this phone's data; ↶ takes it back."
            "Above Backup, a line says whether the phone has agreed to keep your data when it runs low on space. It can only agree when the app is opened over https, as at https://gym.local."
            "Reset everything starts over; the ↶ button in the top bar can still take it back."]}
   {:id    :undo
    :title "Undo"
    :items ["The ↶ button in the top bar takes back the last change of any kind: a log, a run of set adjustments on one lift, a setting, a new plan."
            "Other changes also show a short message with its own Undo."]}])

(def shortcut-intro "With a keyboard:")

(>defn text
  "Every word the guide shows, for searching and tests."
  []
  [=> :string]
  (str/join "\n" (concat quickstart
                         (mapcat (fn [s] (cons (:title s) (:items s))) sections)
                         [shortcut-intro]
                         (map (fn [[k what]] (str k " " what)) v/shortcuts))))
